package com.codegenesis.platform.langgraph4j.node;

import com.codegenesis.platform.core.builder.VueProjectBuilder;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.langgraph4j.state.WorkflowContext;
import com.codegenesis.platform.utils.SpringContextUtil;
import lombok.extern.slf4j.Slf4j;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.prebuilt.MessagesState;

import java.io.File;

import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * 项目构建节点
 */
@Slf4j
public class ProjectBuilderNode {

    public static AsyncNodeAction<MessagesState<String>> create() {
        return node_async(state -> {
            WorkflowContext context = WorkflowContext.getContext(state);
            log.info("执行节点: 项目构建");

            String generatedCodeDir = context.getGeneratedCodeDir();
            var result = SpringContextUtil.getBean(VueProjectBuilder.class).checkProject(generatedCodeDir);
            if (!result.passed()) {
                // Never report the unbuilt source tree as a valid preview.
                throw new BusinessException(ErrorCode.OPERATION_ERROR, result.message());
            }
            String buildResultDir = generatedCodeDir + File.separator + "dist";
            // 更新状态
            context.setCurrentStep("项目构建");
            context.setBuildResultDir(buildResultDir);
            log.info("项目构建节点完成，最终目录: {}", buildResultDir);
            return WorkflowContext.saveContext(context);
        });
    }
}
