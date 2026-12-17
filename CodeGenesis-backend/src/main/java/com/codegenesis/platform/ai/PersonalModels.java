package com.codegenesis.platform.ai;

import com.codegenesis.platform.config.AiModelAccess;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.modelsettings.ModelProfile;
import com.codegenesis.platform.monitor.AiModelMonitorListener;
import dev.langchain4j.http.client.spring.restclient.SpringRestClient;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.core.task.VirtualThreadTaskExecutor;

import java.util.List;

/** Personal clients live for one operation. Leave provider-specific sampling and reasoning options unset. */
final class PersonalModels {
    private PersonalModels() {}

    static ChatModel chat(ModelProfile profile) {
        return OpenAiChatModel.builder()
                .baseUrl(profile.baseUrl())
                .apiKey(key(profile))
                .modelName(profile.model())
                .maxRetries(0)
                .logRequests(false)
                .logResponses(false)
                .build();
    }

    static StreamingChatModel stream(ModelProfile profile, AiModelMonitorListener monitor) {
        return OpenAiStreamingChatModel.builder()
                // The default transport starts a persistent worker pool for every streaming client.
                .httpClientBuilder(SpringRestClient.builder().streamingRequestExecutor(new VirtualThreadTaskExecutor()))
                .baseUrl(profile.baseUrl())
                .apiKey(key(profile))
                .modelName(profile.model())
                .logRequests(false)
                .logResponses(false)
                .listeners(List.of(monitor))
                .build();
    }

    private static String key(ModelProfile profile) {
        String key = profile.apiKey();
        if (!AiModelAccess.configured(key) || !key.matches("[!-~]+")) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "请检查个人模型的 API Key");
        }
        return key;
    }
}
