package com.codegenesis.platform.controller;

import cn.hutool.core.util.StrUtil;
import com.codegenesis.platform.annotation.AuthCheck;
import com.codegenesis.platform.constant.UserConstant;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.exception.ThrowUtils;
import com.codegenesis.platform.langgraph4j.CodeGenWorkflow;
import com.codegenesis.platform.langgraph4j.state.WorkflowContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

/**
 * 工作流 SSE 控制器
 * 演示 LangGraph4j 工作流的流式输出功能（需管理员权限，防止匿名滥用）
 */
@RestController
@RequestMapping("/workflow")
@Slf4j
public class WorkflowSseController {

    /**
     * 同步执行工作流
     */
    @PostMapping("/execute")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public WorkflowContext executeWorkflow(@RequestParam String prompt) {
        ThrowUtils.throwIf(StrUtil.isBlank(prompt), ErrorCode.PARAMS_ERROR, "提示词不能为空");
        log.info("收到同步工作流执行请求");
        return new CodeGenWorkflow().executeWorkflow(prompt);
    }

    /**
     * Flux 流式执行工作流
     */
    @GetMapping(value = "/execute-flux", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public Flux<String> executeWorkflowWithFlux(@RequestParam String prompt) {
        ThrowUtils.throwIf(StrUtil.isBlank(prompt), ErrorCode.PARAMS_ERROR, "提示词不能为空");
        log.info("收到 Flux 工作流执行请求");
        return new CodeGenWorkflow().executeWorkflowWithFlux(prompt);
    }

    /**
     * SSE 流式执行工作流
     */
    @GetMapping(value = "/execute-sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public SseEmitter executeWorkflowWithSse(@RequestParam String prompt) {
        ThrowUtils.throwIf(StrUtil.isBlank(prompt), ErrorCode.PARAMS_ERROR, "提示词不能为空");
        log.info("收到 SSE 工作流执行请求");
        return new CodeGenWorkflow().executeWorkflowWithSse(prompt);
    }
}
