package com.codegenesis.platform.config;

import com.alibaba.dashscope.aigc.imagesynthesis.ImageSynthesis;
import com.alibaba.dashscope.aigc.imagesynthesis.ImageSynthesisParam;
import com.codegenesis.platform.ai.AiCodeGenTypeRoutingService;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.langgraph4j.tools.LogoGeneratorTool;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import com.codegenesis.platform.monitor.AiModelMetricsCollector;
import com.codegenesis.platform.monitor.AiModelMonitorListener;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.openai.spring.AutoConfig;
import dev.langchain4j.service.AiServices;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;

class DashScopeClientTest {
    private static final String TEST_KEY = "local-test-credential";
    private static final String PREFIX = "langchain4j.open-ai.";
    private static final List<String> MODELS = List.of(
            "chat-model", "routing-chat-model", "streaming-chat-model", "reasoning-streaming-chat-model");

    private ApplicationContextRunner clients(String resource) throws IOException {
        var yaml = new YamlPropertySourceLoader().load(resource, new ClassPathResource(resource));
        return new ApplicationContextRunner()
                .withInitializer(ctx -> {
                    var sources = ctx.getEnvironment().getPropertySources();
                    sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                    sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                    yaml.forEach(sources::addLast);
                })
                .withConfiguration(AutoConfigurations.of(AutoConfig.class))
                .withUserConfiguration(OpenAiStarterKeyGuard.class, RoutingAiModelConfig.class, StreamingChatModelConfig.class,
                        ReasoningStreamingChatModelConfig.class, LogoGeneratorTool.class,
                        AiModelMonitorListener.class, AiModelMetricsCollector.class)
                .withBean(SimpleMeterRegistry.class);
    }

    private HttpServer startServer(List<JsonNode> requests) throws IOException {
        var mapper = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/compatible-mode/v1/chat/completions", exchange -> {
            try (exchange) {
                if (!("Bearer " + TEST_KEY).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                JsonNode body = mapper.readTree(exchange.getRequestBody());
                requests.add(body);
                boolean stream = body.path("stream").asBoolean();
                String reply = stream ? """
                        data: {"choices":[{"delta":{"content":"HTML"},"finish_reason":"stop"}]}

                        data: [DONE]

                        """ : """
                        {"choices":[{"message":{"role":"assistant","content":"HTML"},"finish_reason":"stop"}]}
                        """;
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", stream ? "text/event-stream" : "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        return server;
    }

    private void assertStream(StreamingChatModel model) throws Exception {
        var result = new CompletableFuture<String>();
        model.chat("test", new StreamingChatResponseHandler() {
            public void onPartialResponse(String text) {}

            public void onCompleteResponse(ChatResponse response) {
                result.complete(response.aiMessage().text());
            }

            public void onError(Throwable error) {
                result.completeExceptionally(error);
            }
        });
        assertEquals("HTML", result.get(5, TimeUnit.SECONDS));
    }

    @ParameterizedTest
    @ValueSource(strings = {"application.yml", "application-prod-sample.yml"})
    void oneCredentialReachesChatRoutingStreamingAndLogoClients(String resource) throws Exception {
        var requests = new CopyOnWriteArrayList<JsonNode>();
        var server = startServer(requests);
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/compatible-mode/v1";
            var runner = clients(resource).withPropertyValues("DASHSCOPE_API_KEY=" + TEST_KEY);
            for (String model : MODELS) {
                runner = runner.withPropertyValues(PREFIX + model + ".base-url=" + endpoint);
            }
            runner.run(ctx -> {
                var chat = ctx.getBean("openAiChatModel", ChatModel.class);
                assertEquals("HTML", chat.chat("test"));
                var router = AiServices.builder(AiCodeGenTypeRoutingService.class)
                        .chatModel(ctx.getBean("routingChatModelPrototype", ChatModel.class)).build();
                assertEquals(CodeGenTypeEnum.HTML, router.routeCodeGenType("test"));
                assertStream(ctx.getBean("streamingChatModelPrototype", StreamingChatModel.class));
                assertStream(ctx.getBean("reasoningStreamingChatModelPrototype", StreamingChatModel.class));

                assertEquals(MODELS.size(), requests.size());
                for (int i = 0; i < requests.size(); i++) {
                    JsonNode body = requests.get(i);
                    String config = PREFIX + MODELS.get(i) + ".";
                    assertEquals(ctx.getEnvironment().getRequiredProperty(config + "model-name"), body.path("model").asText());
                    assertEquals(MODELS.get(i).contains("streaming"), body.path("stream").asBoolean());
                    assertEquals(ctx.getEnvironment().getProperty(config + "reasoning-effort", ""),
                            body.path("reasoning_effort").asText());
                    assertFalse(body.toString().contains(TEST_KEY));
                }
                try (var mock = mockConstruction(ImageSynthesis.class)) {
                    ctx.getBean(LogoGeneratorTool.class).generateLogos("test");
                    var param = ArgumentCaptor.forClass(ImageSynthesisParam.class);
                    verify(mock.constructed().getFirst()).call(param.capture());
                    assertEquals(TEST_KEY, param.getValue().getApiKey());
                }
            });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sharedSpringPropertyOverridesDefaultWithoutExposingKeyInConfigStrings() throws Exception {
        clients("application.yml").withPropertyValues("dashscope.api-key=" + TEST_KEY).run(ctx -> {
            for (String model : MODELS) {
                assertEquals(TEST_KEY, ctx.getEnvironment().getProperty(PREFIX + model + ".api-key"));
            }
            for (var type : List.of(RoutingAiModelConfig.class, StreamingChatModelConfig.class,
                    ReasoningStreamingChatModelConfig.class)) {
                assertFalse(ctx.getBean(type).toString().contains(TEST_KEY));
            }
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    void missingOrBlankKeyAllowsStartupWithoutSendingRequests(String key) throws Exception {
        var runner = clients("application.yml").withPropertyValues(
                PREFIX + "chat-model.base-url=http://127.0.0.1:1",
                PREFIX + "streaming-chat-model.base-url=http://127.0.0.1:1");
        if (key != null) runner = runner.withPropertyValues("DASHSCOPE_API_KEY=" + key);
        runner.run(ctx -> {
            var chat = ctx.getBean("openAiChatModel", ChatModel.class);
            assertThrows(BusinessException.class, () -> chat.chat("test"));
            var handler = mock(StreamingChatResponseHandler.class);
            ctx.getBean("openAiStreamingChatModel", StreamingChatModel.class).chat("test", handler);
            verify(handler).onError(isA(BusinessException.class));
            try (var mock = mockConstruction(ImageSynthesis.class)) {
                assertTrue(ctx.getBean(LogoGeneratorTool.class).generateLogos("test").isEmpty());
                assertTrue(mock.constructed().isEmpty());
            }
        });
    }
}
