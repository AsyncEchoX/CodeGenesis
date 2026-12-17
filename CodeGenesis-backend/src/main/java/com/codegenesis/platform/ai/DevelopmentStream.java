package com.codegenesis.platform.ai;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;

import java.util.List;
import java.util.Set;

/** One per operation. Counts real requests, including tool continuations, before forwarding completion. */
public final class DevelopmentStream implements StreamingChatModel, AutoCloseable {
    public record Usage(int calls, Integer tokens) {}

    private final StreamingChatModel delegate;
    private volatile boolean closed;
    private int calls;
    private int reported;
    private int tokens;

    public DevelopmentStream(StreamingChatModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public void chat(ChatRequest request, StreamingChatResponseHandler handler) {
        if (closed) {
            handler.onError(new BusinessException(ErrorCode.GENERATION_CANCELLED));
            return;
        }
        synchronized (this) { calls++; }
        delegate.chat(request, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partial) {
                if (!closed) handler.onPartialResponse(partial);
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                // Do not hand a late tool request back to AiServices after the operation has ended.
                if (closed) return;
                var usage = response.tokenUsage();
                if (usage != null && usage.totalTokenCount() != null && usage.totalTokenCount() > 0) {
                    synchronized (DevelopmentStream.this) {
                        reported++;
                        tokens += usage.totalTokenCount();
                    }
                }
                handler.onCompleteResponse(response);
            }

            @Override
            public void onError(Throwable error) {
                if (!closed) handler.onError(error);
            }
        });
    }

    /** Never report partial totals as the cost of a full round. */
    public synchronized Usage finishRound() {
        var result = new Usage(calls, calls > 0 && reported == calls ? tokens : null);
        calls = reported = tokens = 0;
        return result;
    }

    @Override public ChatRequestParameters defaultRequestParameters() { return delegate.defaultRequestParameters(); }
    @Override public List<ChatModelListener> listeners() { return delegate.listeners(); }
    @Override public ModelProvider provider() { return delegate.provider(); }
    @Override public Set<Capability> supportedCapabilities() { return delegate.supportedCapabilities(); }
    @Override public void close() { closed = true; }
}
