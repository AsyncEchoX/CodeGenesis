package com.codegenesis.platform.version;

import com.codegenesis.platform.ai.AiCodeGenTypeRoutingServiceFactory;
import com.codegenesis.platform.ai.AiCodeGeneratorServiceFactory;
import com.codegenesis.platform.ai.tools.ToolManager;
import com.codegenesis.platform.core.AiCodeGeneratorFacade;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.model.dto.app.AppAddRequest;
import com.codegenesis.platform.model.entity.User;
import com.codegenesis.platform.modelsettings.ModelProfile;
import com.codegenesis.platform.modelsettings.ModelSettingsService;
import com.codegenesis.platform.monitor.AiModelMonitorListener;
import com.codegenesis.platform.service.impl.AppServiceImpl;
import com.codegenesis.platform.utils.SpringContextUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.codegenesis.platform.model.enums.CodeGenTypeEnum.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

@ExtendWith(OutputCaptureExtension.class)
class PersonalModelTest {
    private record Call(String path, String authorization, JsonNode body) {}
    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final ModelSettingsService settings = mock(ModelSettingsService.class);
    private final AiCodeGenTypeRoutingServiceFactory routers = new AiCodeGenTypeRoutingServiceFactory();
    private final AiCodeGeneratorServiceFactory generators = new AiCodeGeneratorServiceFactory();
    @TempDir Path root;
    private HttpServer server;

    @BeforeEach
    void setup() throws IOException {
        setField(routers, "modelSettingsService", settings);
        setField(generators, "modelSettingsService", settings);
        setField(generators, "chatModel", mock(ChatModel.class));
        setField(generators, "toolManager", new ToolManager());
        setField(generators, "aiModelMonitorListener", mock(AiModelMonitorListener.class));

        var json = new ObjectMapper();
        var toolRequested = new AtomicBoolean();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                JsonNode body = json.readTree(exchange.getRequestBody());
                calls.add(new Call(exchange.getRequestURI().getPath(), authorization, body));
                boolean stream = body.path("stream").asBoolean();
                boolean rejected = "Bearer local-rejected".equals(authorization);
                String result;
                if (rejected) {
                    result = """
                            {"error":{"message":"private-body local-rejected"}}
                            """;
                } else if (!stream && "Bearer local-team".equals(authorization)) {
                    String review = json.writeValueAsString("""
                            {"verdict":"PASS","summary":"需求与代码一致","issues":[]}
                            """);
                    result = """
                            {"choices":[{"message":{"role":"assistant","content":%s},"finish_reason":"stop"}],
                             "usage":{"prompt_tokens":80,"completion_tokens":14,"total_tokens":94}}
                            """.formatted(review);
                } else if (!stream) {
                    result = """
                            {"choices":[{"message":{"role":"assistant","content":"HTML"},"finish_reason":"stop"}]}
                            """;
                } else if (body.has("tools") && !toolRequested.getAndSet(true)) {
                    result = """
                            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"t1","type":"function","function":{"name":"exit","arguments":"{}"}}]},"finish_reason":"tool_calls"}]}

                            data: [DONE]

                            """;
                } else {
                    result = """
                            data: {"choices":[{"delta":{"content":"HTML"},"finish_reason":"stop"}]}

                            data: [DONE]

                            """;
                }
                byte[] bytes = result.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", stream && !rejected ? "text/event-stream" : "application/json");
                exchange.sendResponseHeaders(rejected ? 401 : 200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void configure(long actor, String id) {
        var profile = spy(new ModelProfile("openai", "model-" + id, "local-" + id));
        doReturn("http://127.0.0.1:" + server.getAddress().getPort() + "/" + id).when(profile).baseUrl();
        when(settings.find(actor)).thenReturn(Optional.of(profile));
    }

    private void assertCall(int index, String id, boolean stream, boolean tools) {
        Call call = calls.get(index);
        assertEquals("/" + id + "/chat/completions", call.path());
        assertEquals("Bearer local-" + id, call.authorization());
        assertEquals("model-" + id, call.body().path("model").asText());
        assertEquals(stream, call.body().path("stream").asBoolean());
        assertEquals(tools, !call.body().path("tools").isEmpty());
        assertFalse(call.body().has("reasoning_effort"));
        assertFalse(call.body().toString().contains("local-" + id));
    }

    @Test
    void interleavedGenerationUsesEachActorsCredentialsAndHonorsKeyChanges() {
        configure(1, "first");
        configure(2, "second");
        var router = routers.createAiCodeGenTypeRoutingService(1);
        var html = generators.createForMemory(HTML, MessageWindowChatMemory.withMaxMessages(20), root, 1);
        var multi = generators.createForMemory(MULTI_FILE, MessageWindowChatMemory.withMaxMessages(20), root, 2);
        configure(1, "updated");
        var vue = generators.createForMemory(VUE_PROJECT, MessageWindowChatMemory.withMaxMessages(20), root, 1);

        assertEquals(HTML, router.routeCodeGenType("页面"));
        assertEquals("HTML", multi.generateMultiFileCodeStream("多文件").blockLast(TIMEOUT));
        assertEquals("HTML", html.generateHtmlCodeStream("单文件").blockLast(TIMEOUT));
        var tokens = vue.generateVueProjectCodeStream(1, "工程");
        assertTrue(new AiCodeGeneratorFacade().consume(tokens, () -> {}).blockLast(TIMEOUT).contains("HTML"));

        assertEquals(5, calls.size());
        assertCall(0, "first", false, false);
        assertCall(1, "second", true, false);
        assertCall(2, "first", true, false);
        assertCall(3, "updated", true, true);
        assertCall(4, "updated", true, true);
        assertTrue(calls.get(4).body().path("messages").toString().contains("tool_call_id"));
    }

    @Test
    void twoAgentsKeepOneSelectedAccountButNeverShareToolsOrMemory() throws IOException {
        configure(17, "team");
        var session = generators.openSession(HTML, 17);
        var store = new SnapshotStore(root.toString(), null);
        var source = store.prepare(3, 41, null);
        java.nio.file.Files.writeString(source.resolve("index.html"), "<html>candidate-page</html>");
        var candidate = store.checkCandidate(3, 41, "html");
        var memory = MessageWindowChatMemory.withMaxMessages(20);
        memory.add(dev.langchain4j.data.message.UserMessage.from("prior-turn-not-for-review"));
        memory.add(dev.langchain4j.data.message.AiMessage.from("ok"));
        assertEquals("HTML", session.developer().apply(memory, source).generateHtmlCodeStream("生成").blockLast(TIMEOUT));
        configure(17, "rotated");
        var verdict = CodeReviewer.review(session.reviewer(), "生成", null, candidate);
        assertTrue(verdict.passed());
        assertEquals(94, verdict.tokens());
        var development = session.stream().finishRound();
        assertEquals(1, development.calls());
        assertNull(development.tokens());
        assertEquals(2, calls.size());
        assertCall(0, "team", true, false);
        assertCall(1, "team", false, false);
        var review = calls.getLast().body().path("messages");
        assertEquals(2, review.size());
        assertTrue(calls.getFirst().body().toString().contains("prior-turn-not-for-review"));
        assertFalse(review.toString().contains("prior-turn-not-for-review"));
        assertTrue(review.toString().contains("candidate-page"));
        assertTrue(review.get(0).path("content").asText().contains("只读"));
    }

    @Test
    void rejectedPersonalKeyStopsCreationAndGenerationWithoutRetryOrDisclosure(CapturedOutput output) {
        configure(17, "rejected");
        var apps = new AppServiceImpl();
        setField(apps, "aiCodeGenTypeRoutingServiceFactory", routers);
        var request = new AppAddRequest();
        request.setInitPrompt("生成页面");
        var user = new User();
        user.setId(17L);
        var creation = assertThrows(BusinessException.class, () -> apps.createApp(request, user));

        var versions = mock(VersionService.class);
        var ledger = mock(VersionLedger.class);
        var app = new VersionLedger.AppState(82, 17, "html", null, null, 23L, null);
        var op = new VersionLedger.Operation(23, "request", "GENERATE", "GENERATING", null, null, null, null);
        var ticket = new VersionLedger.Ticket(app, op, null, false);
        when(versions.begin(82, 17, "GENERATE", 0L, null, "request", "页面", GenerationMode.FAST)).thenReturn(ticket);
        when(versions.interruption(ticket)).thenReturn(reactor.core.publisher.Mono.never());
        var generator = new VersionGeneration(versions, ledger, mock(SnapshotStore.class), generators, null, null);
        var generation = assertThrows(BusinessException.class,
                () -> generator.generate(82, 17, "页面", 0L, "request").blockLast(TIMEOUT));
        verify(ledger).fail(ticket, generation);
        for (var failure : List.of(creation, generation)) {
            assertTrue(failure.getMessage().contains("模型权限"));
            assertNull(failure.getCause());
            assertFalse(failure.getMessage().contains("local-rejected"));
            assertFalse(failure.getMessage().contains("private-body"));
        }
        assertFalse(output.getAll().contains("local-rejected"));
        assertFalse(output.getAll().contains("private-body"));
        assertEquals(2, calls.size());
        assertCall(0, "rejected", false, false);
        assertCall(1, "rejected", true, false);
    }

    @Test
    void onlyAbsentSettingsUseServerDefaults() {
        try (var context = mockStatic(SpringContextUtil.class)) {
            context.when(() -> SpringContextUtil.getBean("routingChatModelPrototype", ChatModel.class))
                    .thenReturn(mock(ChatModel.class));
            context.when(() -> SpringContextUtil.getBean("streamingChatModelPrototype", StreamingChatModel.class))
                    .thenReturn(mock(StreamingChatModel.class));
            var memory = MessageWindowChatMemory.withMaxMessages(20);
            when(settings.find(7)).thenReturn(Optional.of(new ModelProfile("deepseek", "test", "not-configured")));
            assertThrows(BusinessException.class, () -> routers.createAiCodeGenTypeRoutingService(7));
            assertThrows(BusinessException.class, () -> generators.createForMemory(HTML, memory, root, 7));
            context.verifyNoInteractions();
            when(settings.find(7)).thenReturn(Optional.empty());
            assertNotNull(routers.createAiCodeGenTypeRoutingService(7));
            assertNotNull(generators.createForMemory(HTML, memory, root, 7));
            context.verify(() -> SpringContextUtil.getBean("routingChatModelPrototype", ChatModel.class));
            context.verify(() -> SpringContextUtil.getBean("streamingChatModelPrototype", StreamingChatModel.class));
        }
    }
}
