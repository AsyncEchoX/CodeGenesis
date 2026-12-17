package com.codegenesis.platform.version;

import com.codegenesis.platform.core.builder.VueProjectBuilder;
import com.codegenesis.platform.exception.BusinessException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CodeReviewerTest {
    @TempDir Path root;

    @Test
    void onlyExplicitConsistentJsonCanApproveOrRequestARepair() {
        String good = """
                {"verdict":"PASS","summary":"符合需求","issues":[]}
                """;
        assertTrue(CodeReviewer.parse(good, 1, 0, 0, null).passed());
        var fix = CodeReviewer.parse("""
                {"verdict":"REPAIR","summary":"保存失败","issues":["请检查提交事件"]}
                """, 2, 1, 0, 123);
        assertFalse(fix.passed());
        assertEquals(123, fix.tokens());
        assertTrue(fix.detail().contains("请检查提交事件"));
        for (String bad : List.of("null", "{}", "", "通过", "```json\n" + good + "```", good + good,
                good.replace("PASS", "pass"), good.replace("PASS", "REPAIR"), good.replace("[]", "[1]"),
                good.replace("[]", "[\"阻塞\"]"), good.replace("[]", "null"), good.replace("符合需求", " "),
                good.replace("符合需求", "长".repeat(181)), good.replaceFirst("\\{", "{\"verdict\":\"REPAIR\","),
                good.replaceFirst("\\{", "{\"tool\":\"writeFile\","),
                good.replace("PASS", "REPAIR").replace("[]", "[false]"))) {
            assertThrows(BusinessException.class, () -> CodeReviewer.parse(bad, 1, 0, 0, null), bad);
        }
    }

    @Test
    void evidenceIsBoundedRedactedAndPrioritizesEdits() throws Exception {
        var store = new SnapshotStore(root.toString(), mock(VueProjectBuilder.class));
        var dir = store.prepare(1, 2, null);
        Files.writeString(dir.resolve("index.html"), "<html>Test</html>");
        Files.writeString(dir.resolve(".env"), "private-env");
        Files.writeString(dir.resolve("secret.js"), "private-file");
        Files.writeString(dir.resolve("logo.png"), "private-image");
        Files.writeString(dir.resolve("removed.js"), "private-deleted");
        for (int i = 1; i <= 30; i++) Files.writeString(dir.resolve(i + ".js"), "unchanged");
        var base = store.seal(1, 2, "html", key -> {});
        var edit = store.prepare(1, 3, base.source());
        Files.delete(edit.resolve("removed.js"));
        Files.writeString(edit.resolve("30.js"), "apiKey='private-file-value'; " + "A".repeat(40_000));
        var candidate = store.checkCandidate(1, 3, "html");
        var evidence = CodeReviewer.collect("添加按钮 password=private-user-value", base, candidate);
        assertEquals("30.js", evidence.files().keySet().iterator().next());
        assertEquals(List.of("removed.js"), evidence.removed());
        assertEquals(List.of("30.js"), evidence.truncated());
        assertFalse(evidence.toString().contains("private-"));
        assertTrue(evidence.files().size() <= 24);
        assertTrue(evidence.omitted() > 0);
        assertTrue(evidence.files().values().stream().mapToInt(String::length).sum() <= 48_000);
        var response = CodeReviewer.parse("""
                {"verdict":"PASS","summary":"测试 password=private-leak","issues":[]}
                """, 1, 0, 0, null);
        assertFalse(response.detail().contains("private-leak"));
        var service = mock(ChatModel.class);
        var truncated = ChatResponse.builder().finishReason(FinishReason.LENGTH).aiMessage(AiMessage.from("""
                {"verdict":"PASS","summary":"已修复","issues":[]}
                """)).build();
        when(service.chat(any(SystemMessage.class), any(UserMessage.class))).thenReturn(truncated);
        assertThrows(BusinessException.class, () -> CodeReviewer.review(service, "修复", base, candidate));
    }
}
