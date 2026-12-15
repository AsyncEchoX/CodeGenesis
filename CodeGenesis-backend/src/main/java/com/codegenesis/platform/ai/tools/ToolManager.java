package com.codegenesis.platform.ai.tools;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 工具管理器
 * 统一管理所有工具，提供根据名称获取工具的功能
 */
@Slf4j
@Component
public class ToolManager {

    /**
     * 工具名称到工具实例的映射
     */
    private final Map<String, BaseTool> toolMap = new HashMap<>();

    /**
     * 自动注入所有工具
     */
    @Resource
    private BaseTool[] tools;

    /**
     * 初始化工具映射
     */
    @PostConstruct
    public void initTools() {
        for (BaseTool tool : tools) {
            toolMap.put(tool.getToolName(), tool);
            log.info("注册工具: {} -> {}", tool.getToolName(), tool.getDisplayName());
        }
        log.info("工具管理器初始化完成，共注册 {} 个工具", toolMap.size());
    }


    /**
     * 根据工具名称获取工具实例
     *
     * @param toolName 工具英文名称
     * @return 工具实例
     */
    public BaseTool getTool(String toolName) {
        return toolMap.get(toolName);
    }

    /** 每次生成独立创建工具，避免并发应用共享可写目录。 */
    public BaseTool[] workspaceTools(java.nio.file.Path source) {
        return new BaseTool[] {
                new FileReadTool().inWorkspace(source), new FileWriteTool().inWorkspace(source),
                new FileDeleteTool().inWorkspace(source), new FileModifyTool().inWorkspace(source),
                new FileDirReadTool().inWorkspace(source), new ExitTool()
        };
    }

    public BaseTool[] getAllTools() {
        return tools;
    }
}
