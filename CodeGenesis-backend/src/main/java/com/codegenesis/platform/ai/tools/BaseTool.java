package com.codegenesis.platform.ai.tools;

import cn.hutool.json.JSONObject;
import com.codegenesis.platform.constant.AppConstant;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 工具基类
 * 定义所有工具的通用接口
 */
public abstract class BaseTool {
    // Set only on new, operation-local instances. Singleton tools are reserved for the legacy workflow.
    private Path workspace;

    BaseTool inWorkspace(Path root) {
        workspace = root.toAbsolutePath().normalize();
        return this;
    }


    /**
     * 安全解析项目内文件路径，严格限制在当前 appId 对应的 vue_project 目录内，防止绝对路径或 ../ 路径穿越
     *
     * @param appId        应用 ID
     * @param relativePath 相对路径
     * @param allowRoot    是否允许指向项目根目录本身（如目录读取）
     * @return 规范化后的安全绝对路径
     */
    protected Path resolveSafeProjectPath(Long appId, String relativePath, boolean allowRoot) {
        if (appId == null || appId <= 0) {
            throw new IllegalArgumentException("无效的应用 ID");
        }
        Path projectRoot = workspace != null ? workspace : Paths.get(AppConstant.CODE_OUTPUT_ROOT_DIR, "vue_project_" + appId)
                .toAbsolutePath()
                .normalize();
        String cleaned = relativePath == null ? "" : relativePath.trim();
        while (cleaned.startsWith("/") || cleaned.startsWith("\\")) {
            cleaned = cleaned.substring(1);
        }
        if (cleaned.isEmpty()) {
            if (allowRoot) {
                return projectRoot;
            }
            throw new IllegalArgumentException("文件路径不能为空");
        }
        // 拒绝 Windows 盘符路径（如 C:\...）
        if (cleaned.contains(":")) {
            throw new IllegalArgumentException("不允许使用绝对路径: " + relativePath);
        }
        Path resolved = projectRoot.resolve(cleaned).normalize();
        if (!resolved.startsWith(projectRoot) || (!allowRoot && resolved.equals(projectRoot))) {
            throw new IllegalArgumentException("非法文件路径（越出项目目录）: " + relativePath);
        }
        for (Path part = resolved; part != null && part.startsWith(projectRoot); part = part.getParent()) {
            if (java.nio.file.Files.isSymbolicLink(part)) throw new IllegalArgumentException("项目路径不能是链接");
        }
        return resolved;
    }

    /**
     * 获取工具的英文名称（对应方法名）
     *
     * @return 工具英文名称
     */
    public abstract String getToolName();

    /**
     * 获取工具的中文显示名称
     *
     * @return 工具中文名称
     */
    public abstract String getDisplayName();

    /**
     * 生成工具请求时的返回值（显示给用户）
     *
     * @return 工具请求显示内容
     */
    public String generateToolRequestResponse() {
        return String.format("\n\n[选择工具] %s\n\n", getDisplayName());
    }

    /**
     * 生成工具执行结果格式（保存到数据库）
     *
     * @param arguments 工具执行参数
     * @return 格式化的工具执行结果
     */
    public abstract String generateToolExecutedResult(JSONObject arguments);
}
