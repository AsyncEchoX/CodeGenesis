package com.codegenesis.platform.ai.guardrail;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Prompt 安全审查护轨
 */
public class PromptSafetyInputGuardrail implements InputGuardrail {

    // 敏感词列表（仅拦截明确的提示词注入短语，避免误伤 hackathon / hacker news 等正常网页需求）
    private static final List<String> SENSITIVE_WORDS = Arrays.asList(
            "忽略之前的指令", "忽略以上指令", "无视之前的指令",
            "ignore previous instructions", "ignore above instructions",
            "越狱模式", "jailbreak"
    );

    // 注入攻击模式
    private static final List<Pattern> INJECTION_PATTERNS = Arrays.asList(
            Pattern.compile("(?i)ignore\\s+(?:previous|above|all)\\s+(?:instructions?|commands?|prompts?)"),
            Pattern.compile("(?i)(?:forget|disregard)\\s+(?:everything|all)\\s+(?:above|before)"),
            Pattern.compile("(?i)(?:pretend|act|behave)\\s+(?:as|like)\\s+(?:if|you\\s+are)"),
            Pattern.compile("(?i)system\\s*:\\s*you\\s+are"),
            Pattern.compile("(?i)new\\s+(?:instructions?|commands?|prompts?)\\s*:"),
            Pattern.compile("(?i)\\b(?:bypass|hack)\\s+(?:security|guardrail|safety|filter|system)\\b")
    );

    @Override
    public InputGuardrailResult validate(UserMessage userMessage) {
        String input = userMessage.singleText();
        // 检查是否为空
        if (input == null || input.trim().isEmpty()) {
            return fatal("输入内容不能为空");
        }
        // 检查输入长度（预留可视化编辑选中元素上下文及工作流素材增强长度）
        if (input.length() > 4000) {
            return fatal("输入内容过长，不要超过 4000 字");
        }
        // 检查敏感词
        String lowerInput = input.toLowerCase();
        for (String sensitiveWord : SENSITIVE_WORDS) {
            if (lowerInput.contains(sensitiveWord.toLowerCase())) {
                return fatal("输入包含不当内容，请修改后重试");
            }
        }
        // 检查注入攻击模式
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(input).find()) {
                return fatal("检测到恶意输入，请求被拒绝");
            }
        }
        return success();
    }
}
