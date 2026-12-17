package com.codegenesis.platform.service;

import com.codegenesis.platform.version.VersionGeneration;
import com.mybatisflex.core.query.QueryWrapper;
import com.mybatisflex.core.service.IService;
import com.codegenesis.platform.model.dto.app.AppAddRequest;
import com.codegenesis.platform.model.dto.app.AppQueryRequest;
import com.codegenesis.platform.model.entity.App;
import com.codegenesis.platform.model.entity.User;
import com.codegenesis.platform.model.vo.AppVO;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 应用 服务层。
 */
public interface AppService extends IService<App> {

    /**
     * 通过对话生成应用代码
     *
     * @param appId     应用 ID
     * @param message   提示词
     * @param loginUser 登录用户
     * @param expectedCurrentVersionId 浏览器上次确认的工作版本，首次生成为 0
     * @param requestId 本轮请求号，重试时沿用
     * @param mode 生成模式，省略时使用 FAST
     * @return 生成片段与提交成功事件
     */
    Flux<VersionGeneration.Event> chatToGenCode(
            Long appId, String message, User loginUser, Long expectedCurrentVersionId, String requestId, String mode);

    default Flux<VersionGeneration.Event> chatToGenCode(
            Long appId, String message, User loginUser, Long expectedCurrentVersionId, String requestId) {
        return chatToGenCode(appId, message, loginUser, expectedCurrentVersionId, requestId, null);
    }

    /**
     * 创建应用
     *
     * @param appAddRequest
     * @param loginUser
     * @return
     */
    Long createApp(AppAddRequest appAddRequest, User loginUser);

    /**
     * 应用部署
     *
     * @param appId     应用 ID
     * @param loginUser 登录用户
     * @param expectedCurrentVersionId 待部署的工作版本
     * @param requestId 发布请求号
     * @return 可访问的部署地址
     */
    String deployApp(Long appId, User loginUser, Long expectedCurrentVersionId, String requestId);

    /**
     * 异步生成应用截图并更新封面
     *
     * @param appId  应用ID
     * @param appUrl 应用访问URL
     */
    void generateAppScreenshotAsync(Long appId, String appUrl);

    /**
     * 获取应用封装类
     *
     * @param app
     * @return
     */
    AppVO getAppVO(App app);

    /**
     * 获取应用封装类列表
     *
     * @param appList
     * @return
     */
    List<AppVO> getAppVOList(List<App> appList);

    /**
     * 构造应用查询条件
     *
     * @param appQueryRequest
     * @return
     */
    QueryWrapper getQueryWrapper(AppQueryRequest appQueryRequest);

}
