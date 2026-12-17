# CodeGenesis 前端

使用 Vue 3、TypeScript、Ant Design Vue 和 Vite 构建，Vue Router 管理路由，Pinia 保存登录状态，Axios 负责常规请求，SSE 接收生成内容。

## 启动

先按仓库根目录的 README 启动后端，再在当前目录使用 Node.js 22.12 或更新版本运行以下命令。

```sh
npm ci
npm run dev
```

打开 [创作台](http://localhost:5173/)。开发服务器按 [Vite 配置](vite.config.ts) 将 `/api` 转发到 `http://localhost:8123`。生产环境需配置相应的反向代理，并将非静态资源的前端路由回退到 `index.html`。

`VITE_API_BASE_URL` 控制 API 和静态预览地址，`VITE_DEPLOY_DOMAIN` 控制已部署应用的访问前缀。两者都会进入浏览器构建产物，请勿放入服务端凭据。

## 页面与操作

| 路由 | 页面 | 常用操作 |
| --- | --- | --- |
| `/` | 创作台 | 选择模板或输入需求，按 Ctrl / ⌘ + Enter 创建。通过 `/#mine` 和 `/#featured` 定位列表 |
| `/user/register` | 注册 | 设置账号、密码并确认密码 |
| `/user/login` | 登录 | 使用账号密码登录 |
| `/app/chat/:id` | 对话与预览 | Enter 发送，Shift + Enter 换行。在预览中选择元素后提出修改要求，或下载源码、部署应用 |
| `/app/edit/:id` | 编辑应用 | 应用所有者可改名，管理员还可修改封面和优先级 |
| `/admin/userManage` | 用户管理 | 按账号或用户名筛选用户 |
| `/admin/appManage` | 应用管理 | 检索、编辑、删除应用，设置或取消精选 |
| `/admin/chatManage` | 对话管理 | 检索消息并查看对话。当前后端未提供删除消息接口，确认删除时页面会提示该限制 |

管理页面需要管理员权限。桌面端并排展示对话和实时预览，窄屏下使用标签切换。管理表格在手机上按记录分组显示字段和操作。

## 生成与双 Agent 协作

从创作台或工作台选择快速生成、智能修复或双 Agent。默认快速生成不自动重试，后两种模式最多修复两次。双 Agent 在程序检查后增加独立审查。请先更新单体后端，再启用新版前端。

- [模式选择器](src/components/version/GenerationModePicker.vue) 与 [模式工具](src/utils/generation.ts) 负责显示费用提示、按账号和应用记忆当前标签页选择，并校验进度数据。
- [生成流](src/composables/useGenerationStream.ts) 解析每轮的 `generation-progress` 和文本。轮次增加时重置本轮输出，收到 `version-saved` 后再确认提交。缺少回执时工作台用原请求号查询终态。
- [执行过程](src/components/version/GenerationActivity.vue) 显示检查和审查反馈。收到停止确认后保留原预览。刷新后若仍有活动任务，可按请求号停止。
- [版本回执](src/components/version/VersionReply.vue) 可以直达[运行报告](src/components/version/VersionReport.vue)，回看耗时、变更文件和各次审查。报告页切换版本时忽略旧请求的迟到结果。

[双 Agent 工作台截图](../docs/screenshots/agent-workspace.png) · [事件时序与接口](../docs/agent-harness.md#events) · [移动端截图](../docs/screenshots/agent-report-mobile.png)

## 历史版本

使用单体后端并先完成[数据库升级](../docs/versions.md#升级已有实例)。应用所有者可以从工作台顶部或 AI 回复下的版本号进入历史视图。桌面端支持并排预览，手机端可在基准和选中版本之间切换。恢复生成新的工作版本，保留对话草稿、其他历史版本和线上站点。

- [历史视图](src/components/version/VersionWorkspace.vue) 组织版本列表、双栏预览、源码差异、运行报告和恢复确认。
- [版本状态](src/composables/useVersionHistory.ts) 处理分页、操作状态、恢复和撤销。接口定义见 [appVersionController.ts](src/api/appVersionController.ts)。
- [联调说明](../docs/versions.md#回归测试) 包含使用真实生产构建运行浏览器测试和生成截图的方法。

## 维护与验证

- [App.vue](src/App.vue) 配置组件主题，[theme.css](src/styles/theme.css) 定义全局颜色、排版、焦点和响应式规则。
- [公共组件](src/components/) 包含导航、账号表单布局、模板预览、应用列表和弹窗。[页面](src/pages/) 负责请求与业务状态。
- [路由](src/router/index.ts) 定义页面路径，[访问控制](src/access.ts) 检查管理权限，[接口目录](src/api/) 保存请求函数与类型。
- `npm run type-check` 单独检查类型，`npm run build` 执行类型检查并生成 `dist/`，`npm run preview` 可预览构建结果。

## 许可证

本前端项目采用 MIT 许可证。
