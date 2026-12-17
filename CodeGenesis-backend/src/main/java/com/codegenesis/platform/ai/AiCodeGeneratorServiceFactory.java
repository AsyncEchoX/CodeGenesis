package com.codegenesis.platform.ai;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.codegenesis.platform.ai.guardrail.PromptSafetyInputGuardrail;
import com.codegenesis.platform.ai.tools.ToolManager;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import com.codegenesis.platform.modelsettings.ModelSettingsService;
import com.codegenesis.platform.monitor.AiModelMonitorListener;
import com.codegenesis.platform.service.ChatHistoryService;
import com.codegenesis.platform.utils.SpringContextUtil;
import dev.langchain4j.community.store.memory.chat.redis.RedisChatMemoryStore;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.AiServices;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.nio.file.Path;
import java.util.function.BiFunction;

/**
 * AI 服务创建工厂
 */
@Configuration
@Slf4j
public class AiCodeGeneratorServiceFactory {

    @Resource(name = "openAiChatModel")
    private ChatModel chatModel;

    @Resource
    private RedisChatMemoryStore redisChatMemoryStore;

    @Resource
    private ChatHistoryService chatHistoryService;

    @Resource
    private ToolManager toolManager;

    @Resource
    private ModelSettingsService modelSettingsService;

    @Resource
    private AiModelMonitorListener aiModelMonitorListener;

    /**
     * AI 服务实例缓存
     * 缓存策略：
     * - 最大缓存 1000 个实例
     * - 写入后 30 分钟过期
     * - 访问后 10 分钟过期
     */
    private final Cache<String, AiCodeGeneratorService> serviceCache = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(Duration.ofMinutes(30))
            .expireAfterAccess(Duration.ofMinutes(10))
            .removalListener((key, value, cause) -> {
                log.debug("AI 服务实例被移除，缓存键: {}, 原因: {}", key, cause);
            })
            .build();

    /**
     * 根据 appId 获取服务（为了兼容老逻辑）
     *
     * @param appId
     * @return
     */
    public AiCodeGeneratorService getAiCodeGeneratorService(long appId) {
        return getAiCodeGeneratorService(appId, CodeGenTypeEnum.HTML);
    }

    /**
     * 根据 appId 获取服务
     *
     * @param appId       应用 id
     * @param codeGenType 生成类型
     * @return
     */
    public AiCodeGeneratorService getAiCodeGeneratorService(long appId, CodeGenTypeEnum codeGenType) {
        String cacheKey = buildCacheKey(appId, codeGenType);
        return serviceCache.get(cacheKey, key -> createAiCodeGeneratorService(appId, codeGenType));
    }

    /**
     * 创建新的 AI 服务实例
     *
     * @param appId       应用 id
     * @param codeGenType 生成类型
     * @return
     */
    private AiCodeGeneratorService createAiCodeGeneratorService(long appId, CodeGenTypeEnum codeGenType) {
        log.info("为 appId: {} 创建新的 AI 服务实例", appId);
        // 根据 appId 构建独立的对话记忆
        MessageWindowChatMemory chatMemory = MessageWindowChatMemory
                .builder()
                .id(appId)
                .chatMemoryStore(redisChatMemoryStore)
                .maxMessages(20)
                .build();
        // 从数据库中加载对话历史到记忆中
        chatHistoryService.loadChatHistoryToMemory(appId, chatMemory, 20);
        return createForMemory(codeGenType, chatMemory, null);
    }

    /** Each generation gets a fresh memory and private tools. Never write uncommitted text to app-wide Redis. */
    public AiCodeGeneratorService createForMemory(CodeGenTypeEnum codeGenType, MessageWindowChatMemory chatMemory,
                                                   Path workspace, long actor) {
        return openSession(codeGenType, actor).developer().apply(chatMemory, workspace);
    }

    /** Resolve the account once per operation. The reviewer gets no tools or chat memory. */
    public record Session(BiFunction<MessageWindowChatMemory, Path, AiCodeGeneratorService> developer,
                          ChatModel reviewer, DevelopmentStream stream) {}

    public Session openSession(CodeGenTypeEnum type, long actor) {
        var profile = modelSettingsService.find(actor);
        var chat = profile.map(PersonalModels::chat).orElse(chatModel);
        var stream = new DevelopmentStream(profile.map(p -> PersonalModels.stream(p, aiModelMonitorListener))
                .orElseGet(() -> platformStream(type)));
        return new Session((memory, root) -> build(type, memory, root, chat, stream), chat, stream);
    }

    public AiCodeGeneratorService createForMemory(CodeGenTypeEnum codeGenType, MessageWindowChatMemory chatMemory,
                                                   Path workspace) {
        return build(codeGenType, chatMemory, workspace, chatModel, platformStream(codeGenType));
    }

    private StreamingChatModel platformStream(CodeGenTypeEnum type) {
        String bean = type == CodeGenTypeEnum.VUE_PROJECT
                ? "reasoningStreamingChatModelPrototype" : "streamingChatModelPrototype";
        return SpringContextUtil.getBean(bean, StreamingChatModel.class);
    }

    private AiCodeGeneratorService build(CodeGenTypeEnum codeGenType, MessageWindowChatMemory chatMemory,
                                         Path workspace, ChatModel chat, StreamingChatModel stream) {
        var builder = AiServices.builder(AiCodeGeneratorService.class)
                .chatModel(chat)
                .streamingChatModel(stream)
                .inputGuardrails(new PromptSafetyInputGuardrail());
        return switch (codeGenType) {
            case HTML, MULTI_FILE -> builder.chatMemory(chatMemory).build();
            case VUE_PROJECT -> builder.chatMemoryProvider(memoryId -> chatMemory)
                    .tools(workspace == null ? toolManager.getAllTools() : toolManager.workspaceTools(workspace))
                    .hallucinatedToolNameStrategy(request -> ToolExecutionResultMessage.from(request,
                            "Error: there is no tool called " + request.name()))
                    .maxSequentialToolsInvocations(20)
                    .build();
        };
    }

    /**
     * 创建 AI 代码生成器服务
     *
     * @return
     */
    @Bean
    public AiCodeGeneratorService aiCodeGeneratorService() {
        return getAiCodeGeneratorService(0);
    }

    /**
     * 构造缓存键
     *
     * @param appId
     * @param codeGenType
     * @return
     */
    private String buildCacheKey(long appId, CodeGenTypeEnum codeGenType) {
        return appId + "_" + codeGenType.getValue();
    }
}
