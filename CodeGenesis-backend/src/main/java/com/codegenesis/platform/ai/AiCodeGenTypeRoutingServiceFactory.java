package com.codegenesis.platform.ai;

import com.codegenesis.platform.modelsettings.ModelSettingsService;
import com.codegenesis.platform.utils.SpringContextUtil;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI代码生成类型路由服务工厂
 */
@Slf4j
@Configuration
public class AiCodeGenTypeRoutingServiceFactory {

    @Resource
    private ModelSettingsService modelSettingsService;

    public AiCodeGenTypeRoutingService createAiCodeGenTypeRoutingService(long actor) {
        return modelSettingsService.find(actor)
                .map(profile -> router(PersonalModels.chat(profile)))
                .orElseGet(this::createAiCodeGenTypeRoutingService);
    }

    /**
     * 创建AI代码生成类型路由服务实例
     */
    public AiCodeGenTypeRoutingService createAiCodeGenTypeRoutingService() {
        return router(SpringContextUtil.getBean("routingChatModelPrototype", ChatModel.class));
    }

    private AiCodeGenTypeRoutingService router(ChatModel chatModel) {
        return AiServices.builder(AiCodeGenTypeRoutingService.class)
                .chatModel(chatModel)
                .build();
    }

    /**
     * 默认提供一个 Bean
     */
    @Bean
    public AiCodeGenTypeRoutingService aiCodeGenTypeRoutingService() {
        return createAiCodeGenTypeRoutingService();
    }
}
