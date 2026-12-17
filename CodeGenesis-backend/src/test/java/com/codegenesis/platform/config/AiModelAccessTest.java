package com.codegenesis.platform.config;

import com.codegenesis.platform.ai.AiCodeGenTypeRoutingService;
import com.codegenesis.platform.ai.AiCodeGenTypeRoutingServiceFactory;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.model.dto.app.AppAddRequest;
import com.codegenesis.platform.model.entity.User;
import com.codegenesis.platform.service.impl.AppServiceImpl;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiModelAccessTest {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not-configured", "  not-configured "})
    void missingKeyDoesNotPreventStartupOrTriggerOutboundCalls(String key) {
        var routing = new RoutingAiModelConfig();
        var stream = new StreamingChatModelConfig();
        var reasoning = new ReasoningStreamingChatModelConfig();
        routing.setApiKey(key);
        stream.setApiKey(key);
        reasoning.setApiKey(key);
        var client = routing.routingChatModelPrototype();
        var error = assertThrows(BusinessException.class, () -> client.chat("route"));
        assertTrue(error.getMessage().contains("DASHSCOPE_API_KEY"));
        for (var model : List.of(stream.streamingChatModelPrototype(), reasoning.reasoningStreamingChatModelPrototype())) {
            var handler = mock(StreamingChatResponseHandler.class);
            model.chat("test", handler);
            var failure = ArgumentCaptor.forClass(Throwable.class);
            verify(handler).onError(failure.capture());
            assertEquals(error.getMessage(), failure.getValue().getMessage());
            verifyNoMoreInteractions(handler);
        }
    }

    @Test
    void authenticationFailureDoesNotExposeProviderBodyDuringCreation() {
        var service = new AppServiceImpl();
        var factory = mock(AiCodeGenTypeRoutingServiceFactory.class);
        var routing = mock(AiCodeGenTypeRoutingService.class);
        ReflectionTestUtils.setField(service, "aiCodeGenTypeRoutingServiceFactory", factory);
        when(factory.createAiCodeGenTypeRoutingService(1L)).thenReturn(routing);
        when(routing.routeCodeGenType(anyString())).thenThrow(
                new CompletionException(new AuthenticationException("test-provider-private-body")));
        var request = new AppAddRequest();
        request.setInitPrompt("做一个日历");
        var user = new User();
        user.setId(1L);
        var error = assertThrows(BusinessException.class, () -> service.createApp(request, user));
        assertEquals(ErrorCode.OPERATION_ERROR.getCode(), error.getCode());
        assertTrue(error.getMessage().contains("模型权限"));
        assertFalse(error.getMessage().contains("private-body"));
        assertNull(error.getCause());
    }

    @Test
    void mapsProviderStatusWithoutRewritingLocalErrors() {
        for (int status : List.of(401, 403, 404, 429, 500)) {
            var error = AiModelAccess.safeFailure(new HttpException(status, "test-provider-private-body"));
            var safe = assertInstanceOf(BusinessException.class, error);
            assertEquals((status == 429 ? ErrorCode.TOO_MANY_REQUEST : ErrorCode.OPERATION_ERROR).getCode(), safe.getCode());
            assertFalse(safe.getMessage().contains("private-body"));
        }
        var local = new IllegalArgumentException("local");
        assertSame(local, AiModelAccess.safeFailure(local));
    }
}
