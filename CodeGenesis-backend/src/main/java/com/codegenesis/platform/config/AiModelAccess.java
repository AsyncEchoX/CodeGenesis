package com.codegenesis.platform.config;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import dev.langchain4j.exception.*;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;

/** Keep non-AI features available when the server has no model credentials. */
public final class AiModelAccess {
    private AiModelAccess() {}

    public static boolean configured(String key) {
        return key != null && !key.isBlank() && !"not-configured".equalsIgnoreCase(key.strip());
    }

    private static BusinessException missingKey() {
        return new BusinessException(ErrorCode.OPERATION_ERROR, "请配置个人模型和 API Key，或在后端设置 DASHSCOPE_API_KEY 并重启");
    }

    static ChatModel unavailableChat() {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                throw missingKey();
            }
        };
    }

    static StreamingChatModel unavailableStream() {
        return new StreamingChatModel() {
            @Override
            public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                handler.onError(missingKey());
            }
        };
    }

    /** Never propagate the provider's raw response body into logs or user-facing events. */
    public static Throwable safeFailure(Throwable error) {
        Throwable current = error;
        boolean modelFailure = false;
        for (int depth = 0; current != null && depth < 12; depth++, current = current.getCause()) {
            if (current instanceof BusinessException) return current;
            int status = current instanceof HttpException http ? http.statusCode() : 0;
            if (current instanceof AuthenticationException || status == 401 || status == 403) {
                return new BusinessException(ErrorCode.OPERATION_ERROR, "AI 服务拒绝访问，请检查 API Key、模型权限和服务区域");
            }
            if (current instanceof RateLimitException || status == 429) {
                return new BusinessException(ErrorCode.TOO_MANY_REQUEST, "AI 服务限流或额度不足，请检查配额或稍后重试");
            }
            if (current instanceof ModelNotFoundException || status == 404) {
                return new BusinessException(ErrorCode.OPERATION_ERROR, "找不到 AI 模型，请检查模型名称和接口地址");
            }
            if (current instanceof TimeoutException || current instanceof java.net.http.HttpTimeoutException) {
                return new BusinessException(ErrorCode.OPERATION_ERROR, "AI 服务响应超时，请稍后重试");
            }
            modelFailure |= current instanceof LangChain4jException;
        }
        return modelFailure
                ? new BusinessException(ErrorCode.OPERATION_ERROR, "AI 服务调用失败，请检查模型配置和网络连接")
                : error;
    }
}
