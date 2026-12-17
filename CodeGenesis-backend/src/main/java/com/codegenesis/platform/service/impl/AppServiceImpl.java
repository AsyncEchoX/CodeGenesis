package com.codegenesis.platform.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.mybatisflex.core.query.QueryWrapper;
import com.mybatisflex.spring.service.impl.ServiceImpl;
import com.codegenesis.platform.ai.AiCodeGenTypeRoutingServiceFactory;
import com.codegenesis.platform.config.AiModelAccess;
import com.codegenesis.platform.version.VersionGeneration;
import com.codegenesis.platform.version.VersionService;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.exception.ThrowUtils;
import com.codegenesis.platform.model.dto.app.AppAddRequest;
import com.codegenesis.platform.model.dto.app.AppQueryRequest;
import com.codegenesis.platform.model.entity.App;
import com.codegenesis.platform.mapper.AppMapper;
import com.codegenesis.platform.model.entity.User;
import com.codegenesis.platform.model.enums.CodeGenTypeEnum;
import com.codegenesis.platform.model.vo.AppVO;
import com.codegenesis.platform.model.vo.UserVO;
import com.codegenesis.platform.service.AppService;
import com.codegenesis.platform.service.ChatHistoryService;
import com.codegenesis.platform.service.ScreenshotService;
import com.codegenesis.platform.service.UserService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 应用 服务层实现。
 */
@Service
@Slf4j
public class AppServiceImpl extends ServiceImpl<AppMapper, App> implements AppService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "appName", "codeGenType", "priority", "deployedTime", "editTime", "createTime", "updateTime"
    );

    @Value("${code.deploy-host:http://localhost}")
    private String deployHost;

    @Resource
    private UserService userService;

    @Resource
    private VersionGeneration versionGeneration;

    @Resource
    private VersionService versionService;

    @Resource
    private ChatHistoryService chatHistoryService;

    @Resource
    private ScreenshotService screenshotService;

    @Resource
    private AiCodeGenTypeRoutingServiceFactory aiCodeGenTypeRoutingServiceFactory;

    @Override
    public Flux<VersionGeneration.Event> chatToGenCode(Long appId, String message, User loginUser,
                                                        Long expectedCurrentVersionId, String requestId, String mode) {
        ThrowUtils.throwIf(appId == null || appId <= 0 || StrUtil.isBlank(message), ErrorCode.PARAMS_ERROR);
        return versionGeneration.generate(appId, loginUser.getId(), message, expectedCurrentVersionId, requestId, mode);
    }

    @Override
    public Long createApp(AppAddRequest appAddRequest, User loginUser) {
        // 参数校验
        String initPrompt = appAddRequest.getInitPrompt();
        ThrowUtils.throwIf(StrUtil.isBlank(initPrompt), ErrorCode.PARAMS_ERROR, "初始化 prompt 不能为空");
        // 构造入库对象
        App app = new App();
        BeanUtil.copyProperties(appAddRequest, app);
        app.setUserId(loginUser.getId());
        // 应用名称暂时为 initPrompt 前 12 位
        app.setAppName(initPrompt.substring(0, Math.min(initPrompt.length(), 12)));
        // 使用 AI 智能选择代码生成类型（多例模式）
        CodeGenTypeEnum selectedCodeGenType;
        try {
            selectedCodeGenType = aiCodeGenTypeRoutingServiceFactory
                    .createAiCodeGenTypeRoutingService(loginUser.getId()).routeCodeGenType(initPrompt);
        } catch (RuntimeException error) {
            if (AiModelAccess.safeFailure(error) instanceof BusinessException safe) throw safe;
            log.warn("AI 路由失败，异常类型 {}", error.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "AI 路由失败，请检查模型配置和网络连接");
        }
        ThrowUtils.throwIf(selectedCodeGenType == null, ErrorCode.OPERATION_ERROR, "AI 未返回有效的应用类型，请重试");
        app.setCodeGenType(selectedCodeGenType.getValue());
        // 插入数据库
        boolean result = this.save(app);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        log.info("应用创建成功，ID: {}, 类型: {}", app.getId(), selectedCodeGenType.getValue());
        return app.getId();
    }

    @Override
    public String deployApp(Long appId, User loginUser, Long expectedCurrentVersionId, String requestId) {
        var published = versionService.publish(appId, loginUser.getId(), expectedCurrentVersionId, requestId);
        String url = deployHost.replaceAll("/+$", "") + "/" + published.key() + "/";
        if (!published.replay()) generateAppScreenshotAsync(appId, url);
        return url;
    }

    /**
     * 异步生成应用截图并更新封面
     *
     * @param appId  应用ID
     * @param appUrl 应用访问URL
     */
    @Override
    public void generateAppScreenshotAsync(Long appId, String appUrl) {
        // 使用虚拟线程并执行，捕获未配置 COS 或网络异常，避免虚拟线程未捕获异常崩溃或写入空封面
        Thread.startVirtualThread(() -> {
            try {
                String screenshotUrl = screenshotService.generateAndUploadScreenshot(appUrl);
                if (StrUtil.isBlank(screenshotUrl)) {
                    log.warn("应用 {} 截图未上传（可能未配置 COS），跳过更新封面", appId);
                    return;
                }
                App updateApp = new App();
                updateApp.setId(appId);
                updateApp.setCover(screenshotUrl);
                boolean updated = this.updateById(updateApp);
                if (!updated) {
                    log.warn("更新应用 {} 封面字段失败", appId);
                }
            } catch (Exception e) {
                log.warn("异步生成应用 {} 截图封面跳过或失败: {}", appId, e.getMessage());
            }
        });
    }

    @Override
    public AppVO getAppVO(App app) {
        if (app == null) {
            return null;
        }
        AppVO appVO = new AppVO();
        BeanUtil.copyProperties(app, appVO);
        // 关联查询用户信息
        Long userId = app.getUserId();
        if (userId != null) {
            User user = userService.getById(userId);
            UserVO userVO = userService.getUserVO(user);
            appVO.setUser(userVO);
        }
        return appVO;
    }

    @Override
    public List<AppVO> getAppVOList(List<App> appList) {
        if (CollUtil.isEmpty(appList)) {
            return new ArrayList<>();
        }
        // 批量获取用户信息，避免 N+1 查询问题
        Set<Long> userIds = appList.stream()
                .map(App::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, UserVO> userVOMap = CollUtil.isEmpty(userIds)
                ? Map.of()
                : userService.listByIds(userIds).stream()
                        .collect(Collectors.toMap(User::getId, userService::getUserVO, (a, b) -> a));
        return appList.stream().map(app -> {
            AppVO appVO = new AppVO();
            BeanUtil.copyProperties(app, appVO);
            appVO.setUser(userVOMap.get(app.getUserId()));
            return appVO;
        }).collect(Collectors.toList());
    }

    @Override
    public QueryWrapper getQueryWrapper(AppQueryRequest appQueryRequest) {
        if (appQueryRequest == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请求参数为空");
        }
        Long id = appQueryRequest.getId();
        String appName = appQueryRequest.getAppName();
        String cover = appQueryRequest.getCover();
        String initPrompt = appQueryRequest.getInitPrompt();
        String codeGenType = appQueryRequest.getCodeGenType();
        String deployKey = appQueryRequest.getDeployKey();
        Integer priority = appQueryRequest.getPriority();
        Long userId = appQueryRequest.getUserId();
        String sortField = appQueryRequest.getSortField();
        String sortOrder = appQueryRequest.getSortOrder();
        QueryWrapper queryWrapper = QueryWrapper.create()
                .eq("id", id)
                .like("appName", appName, StrUtil.isNotBlank(appName))
                .like("cover", cover, StrUtil.isNotBlank(cover))
                .like("initPrompt", initPrompt, StrUtil.isNotBlank(initPrompt))
                .eq("codeGenType", codeGenType, StrUtil.isNotBlank(codeGenType))
                .eq("deployKey", deployKey, StrUtil.isNotBlank(deployKey))
                .eq("priority", priority)
                .eq("userId", userId);
        if (StrUtil.isNotBlank(sortField)) {
            ThrowUtils.throwIf(!ALLOWED_SORT_FIELDS.contains(sortField), ErrorCode.PARAMS_ERROR, "非法排序字段");
            boolean isAsc = "ascend".equalsIgnoreCase(sortOrder) || "asc".equalsIgnoreCase(sortOrder);
            queryWrapper.orderBy(sortField, isAsc);
        }
        return queryWrapper;
    }

    /**
     * 删除应用时，关联删除对话历史
     *
     * @param id
     * @return
     */
    @Override
    public boolean removeById(Serializable id) {
        if (id == null) {
            return false;
        }
        long appId = Long.parseLong(id.toString());
        if (appId <= 0) {
            return false;
        }
        // 先删除关联的对话历史
        try {
            chatHistoryService.deleteByAppId(appId);
        } catch (Exception e) {
            log.error("删除应用关联的对话历史失败：{}", e.getMessage());
        }
        // 删除应用
        return super.removeById(id);
    }
}
