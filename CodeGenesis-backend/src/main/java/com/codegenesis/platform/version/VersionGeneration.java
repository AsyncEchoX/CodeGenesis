package com.codegenesis.platform.version;

import com.codegenesis.platform.ai.AiCodeGeneratorServiceFactory;
import com.codegenesis.platform.config.AiModelAccess;
import com.codegenesis.platform.core.AiCodeGeneratorFacade;
import com.codegenesis.platform.core.handler.JsonMessageStreamHandler;
import com.codegenesis.platform.core.parser.CodeParserExecutor;
import com.codegenesis.platform.core.saver.CodeFileSaverExecutor;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import com.codegenesis.platform.monitor.MonitorContext;
import com.codegenesis.platform.monitor.MonitorContextHolder;
import com.codegenesis.platform.version.VersionLedger.*;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Map;

import static com.codegenesis.platform.exception.ErrorCode.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class VersionGeneration {
    public record Event(String name, Map<String, Object> data) {
        static Event saved(Revision v) {
            return new Event("version-saved", Map.of("versionId", Long.toString(v.id()), "versionNo", v.versionNo(),
                    "operationId", Long.toString(v.operationId())));
        }
    }

    private final VersionService versions;
    private final VersionLedger ledger;
    private final SnapshotStore store;
    private final AiCodeGeneratorServiceFactory factory;
    private final AiCodeGeneratorFacade facade;
    private final JsonMessageStreamHandler handler;

    public Flux<Event> generate(long appId, long actor, String prompt, Long expected, String requestId) {
        return Flux.defer(() -> {
            Revision base = versions.baseline(appId, actor);
            if (base != null && expected != null && expected == 0 && base.kind().equals("BASELINE")) {
                // A first edit of an existing site must start with a known imported version.
                return Flux.error(new BusinessException(VERSION_STALE));
            }
            Ticket t = versions.begin(appId, actor, "GENERATE", expected, null, requestId, prompt);
            if (t.replay()) {
                return Flux.just(Event.saved(ledger.revision(appId, t.op().resultVersionId())));
            }
            return Flux.defer(() -> stream(t, actor, prompt))
                    .timeout(Duration.ofMinutes(12))
                    .doOnError(e -> {
                        log.warn("生成操作 {} 未提交，异常类型 {}", t.op().id(), e.getClass().getSimpleName());
                        ledger.fail(t, e);
                    })
                    .doOnCancel(() -> ledger.fail(t, null))
                    .doFinally(signal -> versions.release(t));
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private Flux<Event> stream(Ticket t, long actor, String prompt) {
        var app = t.app();
        var type = CodeGenTypeEnum.getEnumByValue(app.type());
        if (type == null) throw new BusinessException(PARAMS_ERROR, "未知应用类型");
        boolean vue = type == CodeGenTypeEnum.VUE_PROJECT;
        long operation = t.op().id();
        Path source;
        MessageWindowChatMemory memory = MessageWindowChatMemory.builder().id(operation).maxMessages(24).build();
        var base = app.head() == null ? null : versions.snapshot(app.id(), app.head(), true);
        try {
            source = store.prepare(app.id(), operation, vue && base != null ? base.source() : null);
            for (var turn : ledger.turns(app)) {
                if ("user".equals(turn.role())) memory.add(UserMessage.from(turn.text()));
                else memory.add(AiMessage.from(turn.text()));
            }
            if (base != null) seed(memory, base.source(), vue);
        } catch (IOException ex) {
            throw SnapshotStore.damaged();
        }

        var ai = factory.createForMemory(type, memory, source, actor);
        var reply = new StringBuilder();
        var seenTools = new HashSet<String>();
        Flux<String> tokens = Flux.defer(() -> switch (type) {
            case HTML -> ai.generateHtmlCodeStream(prompt);
            case MULTI_FILE -> ai.generateMultiFileCodeStream(prompt);
            case VUE_PROJECT -> facade.consume(ai.generateVueProjectCodeStream(operation, prompt), () -> {});
        });
        Flux<Event> content = tokens.onErrorMap(AiModelAccess::safeFailure).map(chunk -> {
            if (vue) return handler.handleJsonMessageChunk(chunk, reply, seenTools);
            reply.append(chunk);
            return chunk;
        }).filter(s -> !s.isEmpty()).map(chunk -> new Event(null, Map.of("d", chunk)));

        MonitorContext ctx = MonitorContext.builder().appId(Long.toString(app.id())).userId(Long.toString(actor)).build();
        return Flux.<Event>from(subscriber -> {
            MonitorContextHolder.setContext(ctx);
            try {
                content.subscribe(subscriber);
            } finally {
                MonitorContextHolder.clearContext();
            }
        }).concatWith(Mono.fromCallable(() -> {
            ledger.stage(t, vue ? "BUILDING" : "VERIFYING");
            if (!vue) {
                var result = CodeParserExecutor.executeParser(reply.toString(), type);
                CodeFileSaverExecutor.saveInto(result, type, source);
            }
            SnapshotStore.Snapshot sealed = versions.seal(t);
            String summary = prompt.strip().lines().findFirst().orElse("生成应用");
            summary = summary.substring(0, summary.offsetByCodePoints(0, Math.min(64, summary.codePointCount(0, summary.length()))));
            return Event.saved(ledger.commit(t, summary, sealed.key(), reply.toString(), false));
        }).subscribeOn(Schedulers.boundedElastic()));
    }

    private void seed(MessageWindowChatMemory memory, Path source, boolean vue) throws IOException {
        StringBuilder base = new StringBuilder("以本次保存的应用为基准继续修改，保留未要求改变的内容。");
        if (vue) {
            base.append("请先使用文件工具查看当前工程。");
        } else {
            for (String file : new String[]{"index.html", "style.css", "script.js"}) {
                Path path = source.resolve(file);
                if (!Files.isRegularFile(path)) continue;
                if (Files.size(path) > 512_000) throw new BusinessException(VERSION_LIMIT, "源码超过本轮编辑上下文限制");
                base.append("\n").append(file).append("\n").append(Files.readString(path));
            }
        }
        memory.add(UserMessage.from("请以当前工作版本为准。"));
        memory.add(AiMessage.from(base.toString()));
    }
}
