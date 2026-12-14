package com.codegenesis.platform.monitor;

import dev.langchain4j.model.chat.listener.ChatModelErrorContext;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * AI 模型监听器
 */
@Component
public class AiModelMonitorListener implements ChatModelListener {

    // 用于存储请求开始时间的键
    private static final String REQUEST_START_TIME_KEY = "request_start_time";
    // 用于监控上下文传递（因为请求和响应事件的触发不是同一个线程）
    private static final String MONITOR_CONTEXT_KEY = "monitor_context";

    @Resource
    private AiModelMetricsCollector aiModelMetricsCollector;

    @Override
    public void onRequest(ChatModelRequestContext requestContext) {
        requestContext.attributes().put(REQUEST_START_TIME_KEY, Instant.now());
        // 从监控上下文中获取信息（兼容多轮工具调用异步线程或单元测试无上下文场景）
        MonitorContext monitorContext = MonitorContextHolder.getContext();
        String userId = monitorContext != null && monitorContext.getUserId() != null ? monitorContext.getUserId() : "unknown";
        String appId = monitorContext != null && monitorContext.getAppId() != null ? monitorContext.getAppId() : "unknown";
        if (monitorContext != null) {
            requestContext.attributes().put(MONITOR_CONTEXT_KEY, monitorContext);
        }
        String modelName = requestContext.chatRequest() != null && requestContext.chatRequest().modelName() != null
                ? requestContext.chatRequest().modelName() : "unknown";
        aiModelMetricsCollector.recordRequest(userId, appId, modelName, "started");
    }

    @Override
    public void onResponse(ChatModelResponseContext responseContext) {
        Map<Object, Object> attributes = responseContext.attributes();
        MonitorContext context = (MonitorContext) attributes.get(MONITOR_CONTEXT_KEY);
        if (context == null) {
            context = MonitorContextHolder.getContext();
        }
        String userId = context != null && context.getUserId() != null ? context.getUserId() : "unknown";
        String appId = context != null && context.getAppId() != null ? context.getAppId() : "unknown";
        String modelName = responseContext.chatResponse() != null && responseContext.chatResponse().modelName() != null
                ? responseContext.chatResponse().modelName() : "unknown";
        aiModelMetricsCollector.recordRequest(userId, appId, modelName, "success");
        recordResponseTime(attributes, userId, appId, modelName);
        recordTokenUsage(responseContext, userId, appId, modelName);
    }

    @Override
    public void onError(ChatModelErrorContext errorContext) {
        Map<Object, Object> attributes = errorContext.attributes();
        MonitorContext context = attributes != null ? (MonitorContext) attributes.get(MONITOR_CONTEXT_KEY) : null;
        if (context == null) {
            context = MonitorContextHolder.getContext();
        }
        String userId = context != null && context.getUserId() != null ? context.getUserId() : "unknown";
        String appId = context != null && context.getAppId() != null ? context.getAppId() : "unknown";
        String modelName = errorContext.chatRequest() != null && errorContext.chatRequest().modelName() != null
                ? errorContext.chatRequest().modelName() : "unknown";
        String errorMessage = errorContext.error() != null && errorContext.error().getMessage() != null
                ? errorContext.error().getMessage() : "unknown_error";
        aiModelMetricsCollector.recordRequest(userId, appId, modelName, "error");
        aiModelMetricsCollector.recordError(userId, appId, modelName, errorMessage);
        if (attributes != null) {
            recordResponseTime(attributes, userId, appId, modelName);
        }
    }

    /**
     * 记录响应时间
     */
    private void recordResponseTime(Map<Object, Object> attributes, String userId, String appId, String modelName) {
        Instant startTime = (Instant) attributes.get(REQUEST_START_TIME_KEY);
        if (startTime != null) {
            Duration responseTime = Duration.between(startTime, Instant.now());
            aiModelMetricsCollector.recordResponseTime(userId, appId, modelName, responseTime);
        }
    }

    /**
     * 记录Token使用情况
     */
    private void recordTokenUsage(ChatModelResponseContext responseContext, String userId, String appId, String modelName) {
        if (responseContext.chatResponse() == null || responseContext.chatResponse().metadata() == null) {
            return;
        }
        TokenUsage tokenUsage = responseContext.chatResponse().metadata().tokenUsage();
        if (tokenUsage != null) {
            if (tokenUsage.inputTokenCount() != null) {
                aiModelMetricsCollector.recordTokenUsage(userId, appId, modelName, "input", tokenUsage.inputTokenCount());
            }
            if (tokenUsage.outputTokenCount() != null) {
                aiModelMetricsCollector.recordTokenUsage(userId, appId, modelName, "output", tokenUsage.outputTokenCount());
            }
            if (tokenUsage.totalTokenCount() != null) {
                aiModelMetricsCollector.recordTokenUsage(userId, appId, modelName, "total", tokenUsage.totalTokenCount());
            }
        }
    }
}
