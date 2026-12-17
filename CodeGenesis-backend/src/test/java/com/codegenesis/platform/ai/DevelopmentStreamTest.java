package com.codegenesis.platform.ai;

import com.codegenesis.platform.exception.BusinessException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class DevelopmentStreamTest {
    private final StreamingChatModel provider = mock(StreamingChatModel.class);
    private final DevelopmentStream stream = new DevelopmentStream(provider);
    private final StreamingChatResponseHandler consumer = mock(StreamingChatResponseHandler.class);
    private final ChatRequest request = ChatRequest.builder()
            .messages(dev.langchain4j.data.message.UserMessage.from("测试")).build();

    private ChatResponse result(TokenUsage usage) {
        return ChatResponse.builder().aiMessage(AiMessage.from("done")).tokenUsage(usage).build();
    }

    @Test
    void countsEveryContinuationButOmitsIncompleteTotalsAndResetsEachRound() {
        var replies = new java.util.ArrayDeque<>(java.util.List.of(
                result(new TokenUsage(10, 4)), result(new TokenUsage(12, 5)),
                result(new TokenUsage(20, 6)), result(null)));
        doAnswer(call -> {
            call.<StreamingChatResponseHandler>getArgument(1).onCompleteResponse(replies.remove());
            return null;
        }).when(provider).chat(eq(request), any());
        stream.chat(request, consumer);
        stream.chat(request, consumer);
        assertEquals(new DevelopmentStream.Usage(2, 31), stream.finishRound());
        stream.chat(request, consumer);
        stream.chat(request, consumer);
        assertEquals(new DevelopmentStream.Usage(2, null), stream.finishRound());
        assertEquals(new DevelopmentStream.Usage(0, null), stream.finishRound());
    }

    @Test
    void closeRejectsFurtherRequestsAndPreventsLateToolContinuations() {
        stream.chat(request, consumer);
        var callback = ArgumentCaptor.forClass(StreamingChatResponseHandler.class);
        verify(provider).chat(eq(request), callback.capture());
        stream.close();
        callback.getValue().onPartialResponse("late");
        callback.getValue().onCompleteResponse(result(new TokenUsage(5, 3)));
        verifyNoInteractions(consumer);
        stream.chat(request, consumer);
        verify(consumer).onError(any(BusinessException.class));
        verifyNoMoreInteractions(provider);
    }
}
