package com.codegenesis.platform.version;

import com.codegenesis.platform.ai.AiCodeGeneratorServiceFactory;
import com.codegenesis.platform.ai.tools.ToolManager;
import com.codegenesis.platform.core.AiCodeGeneratorFacade;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import com.codegenesis.platform.utils.SpringContextUtil;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Only replace model transport. Run the actual service builder, memory, guardrails and tool executors. */
class VersionModelTest {
    @TempDir Path root;

    private static class LocalModel implements StreamingChatModel {
        final List<ChatRequest> requests = new ArrayList<>();
        boolean writeFile;

        @Override
        public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
            requests.add(request);
            if (writeFile) {
                writeFile = false;
                var tool = ToolExecutionRequest.builder().id("write_1").name("writeFile")
                        .arguments("{\"relativeFilePath\":\"src/title.txt\",\"content\":\"saved-title\"}").build();
                handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from(tool))
                        .finishReason(FinishReason.TOOL_EXECUTION).build());
            } else {
                String output = "<h1>修改完成</h1>";
                handler.onPartialResponse(output);
                handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from(output))
                        .finishReason(FinishReason.STOP).build());
            }
        }
    }

    private AiCodeGeneratorServiceFactory factory() {
        var f = new AiCodeGeneratorServiceFactory();
        ReflectionTestUtils.setField(f, "chatModel", mock(ChatModel.class));
        ReflectionTestUtils.setField(f, "toolManager", new ToolManager());
        return f;
    }

    @Test
    void modelReceivesOnlyTheSuppliedHistoryAndOneNewPrompt() {
        var model = new LocalModel();
        var factory = factory();
        try (var context = mockStatic(SpringContextUtil.class)) {
            context.when(() -> SpringContextUtil.getBean("streamingChatModelPrototype", StreamingChatModel.class))
                    .thenReturn(model);
            var memory = MessageWindowChatMemory.builder().id(101L).maxMessages(24).build();
            memory.add(UserMessage.from("做一张清单"));
            memory.add(AiMessage.from("<h1>saved-base</h1>"));
            var ai = factory.createForMemory(CodeGenTypeEnum.HTML, memory, root);
            assertEquals("<h1>修改完成</h1>", ai.generateHtmlCodeStream("只改标题").blockLast(Duration.ofSeconds(8)));
            var chat = model.requests.getFirst().messages();
            assertTrue(chat.toString().contains("saved-base"));
            assertEquals(1, chat.stream().filter(m -> m.toString().contains("只改标题")).count());

            var next = factory.createForMemory(CodeGenTypeEnum.MULTI_FILE,
                    MessageWindowChatMemory.builder().id(102L).maxMessages(24).build(), root);
            next.generateMultiFileCodeStream("创建一个新页面").blockLast(Duration.ofSeconds(8));
            assertEquals(2, model.requests.size());
            assertFalse(model.requests.getLast().messages().toString().contains("saved-base"));
        }
    }

    @Test
    void toolExecutionIsBoundToTheReservedWorkspace() throws Exception {
        var model = new LocalModel();
        model.writeFile = true;
        var factory = factory();
        var workspace = Files.createDirectory(root.resolve("workspace"));
        var previous = Files.createDirectory(root.resolve("snapshot"));
        try (var context = mockStatic(SpringContextUtil.class)) {
            context.when(() -> SpringContextUtil.getBean("reasoningStreamingChatModelPrototype", StreamingChatModel.class))
                    .thenReturn(model);
            var ai = factory.createForMemory(CodeGenTypeEnum.VUE_PROJECT,
                    MessageWindowChatMemory.builder().id(103L).maxMessages(24).build(), workspace);
            var tokens = ai.generateVueProjectCodeStream(103L, "写入标题文件");
            var output = new AiCodeGeneratorFacade().consume(tokens, () -> {}).collectList().block(Duration.ofSeconds(10));
            assertNotNull(output);
            assertEquals(2, model.requests.size());
            assertTrue(output.toString().contains("修改完成"));
            assertEquals("saved-title", Files.readString(workspace.resolve("src/title.txt")));
            assertFalse(Files.exists(previous.resolve("src/title.txt")));
        }
    }
}
