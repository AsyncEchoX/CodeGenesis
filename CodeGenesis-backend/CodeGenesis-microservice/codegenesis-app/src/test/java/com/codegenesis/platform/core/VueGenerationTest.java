package com.codegenesis.platform.core;

import com.codegenesis.platform.ai.AiCodeGeneratorService;
import com.codegenesis.platform.ai.AiCodeGeneratorServiceFactory;
import com.codegenesis.platform.core.builder.VueProjectBuilder;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.TokenStream;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class VueGenerationTest {
    private final VueProjectBuilder builder = mock(VueProjectBuilder.class);
    private final AtomicReference<Consumer<ChatResponse>> completed = new AtomicReference<>();

    private CompletableFuture<?> generate() {
        var facade = new AiCodeGeneratorFacade();
        var factory = mock(AiCodeGeneratorServiceFactory.class);
        var model = mock(AiCodeGeneratorService.class);
        var stream = mock(TokenStream.class, RETURNS_SELF);
        setField(facade, "aiCodeGeneratorServiceFactory", factory);
        setField(facade, "vueProjectBuilder", builder);
        when(factory.getAiCodeGeneratorService(7L, CodeGenTypeEnum.VUE_PROJECT)).thenReturn(model);
        when(model.generateVueProjectCodeStream(7L, "sample")).thenReturn(stream);
        when(stream.onCompleteResponse(any())).thenAnswer(call -> {
            completed.set(call.getArgument(0));
            return stream;
        });
        return facade.generateAndSaveCodeStream("sample", CodeGenTypeEnum.VUE_PROJECT, 7L).collectList().toFuture();
    }

    @Test
    void rejectedSandboxBuildFailsStreamInsteadOfReportingReady() {
        var finished = new AtomicReference<CompletableFuture<Void>>();
        when(builder.checkProject(endsWith("/vue_project_7"), any())).thenAnswer(call -> {
            finished.set(call.getArgument(1));
            return new VueProjectBuilder.Result(false, false, "沙箱不可用");
        });
        var result = generate();
        completed.get().accept(null);
        var error = assertThrows(CompletionException.class, result::join);
        assertInstanceOf(BusinessException.class, error.getCause());
        assertEquals("沙箱不可用", error.getCause().getMessage());
        assertTrue(finished.get().isDone());
    }

    @Test
    void lateModelCallbackDoesNotStartBuildAfterCancellation() {
        var result = generate();
        assertTrue(result.cancel(true));
        completed.get().accept(null);
        verifyNoInteractions(builder);
    }
}
