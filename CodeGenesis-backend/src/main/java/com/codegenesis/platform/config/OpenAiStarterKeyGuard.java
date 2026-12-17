package com.codegenesis.platform.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.config.InstantiationAwareBeanPostProcessor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** The starter checks for the property, but still creates clients for blank keys and placeholders. */
@Component
@RequiredArgsConstructor
class OpenAiStarterKeyGuard implements InstantiationAwareBeanPostProcessor {
    private final Environment environment;

    @Override
    public Object postProcessBeforeInstantiation(Class<?> beanClass, String beanName) {
        if ("openAiChatModel".equals(beanName)
                && !AiModelAccess.configured(environment.getProperty("langchain4j.open-ai.chat-model.api-key"))) {
            return AiModelAccess.unavailableChat();
        }
        if ("openAiStreamingChatModel".equals(beanName)
                && !AiModelAccess.configured(environment.getProperty("langchain4j.open-ai.streaming-chat-model.api-key"))) {
            return AiModelAccess.unavailableStream();
        }
        return null;
    }
}
