package com.codegenesis.platform;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.langgraph4j.node.ProjectBuilderNode;
import com.codegenesis.platform.langgraph4j.state.WorkflowContext;
import org.bsc.langgraph4j.prebuilt.MessagesState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Path;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CodeGenesisApplicationTests {

    @Test
    void contextLoads() {
    }

    @Test
    void workflowNeverExposesSourceAsPreviewWhenBuildFails(@TempDir Path missingManifest) {
        var context = WorkflowContext.builder().generatedCodeDir(missingManifest.toString()).build();
        var state = new MessagesState<String>(WorkflowContext.saveContext(context));
        var error = assertThrows(BusinessException.class, () -> {
            try {
                ProjectBuilderNode.create().apply(state).join();
            } catch (CompletionException ex) {
                throw ex.getCause();
            }
        });
        assertTrue(error.getMessage().contains("package.json"));
        assertNull(context.getBuildResultDir());
    }

}
