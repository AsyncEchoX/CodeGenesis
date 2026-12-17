# CodeGenesis

用自然语言创建网页应用，在对话中修改、预览和审查代码。每次成功生成都会留下一个可对比、可恢复的版本。确认效果后再部署，或直接下载源码。

**Spring Boot 3 · Java 21 · LangChain4j · Vue 3 · TypeScript · MySQL · Redis**

[快速启动](#本地启动) · [双 Agent 协作](#选择生成模式) · [历史版本](#对比和恢复历史版本) · [个人模型设置](docs/model-settings.md) · [验证](#验证)

**项目实战讲解**　[驾驭工程与双 Agent 协作](docs/agent-harness.md) · [下载图文 PDF](docs/agent-harness.pdf)

> 已使用历史版本功能的实例无需修改数据库结构。早期未接入版本管理的实例请先备份，按[升级说明](docs/versions.md#升级已有实例)执行一次[增量脚本](CodeGenesis-backend/sql/upgrade_versions.sql)。新数据库只需建表。

## 界面预览

以下截图来自独立前端的生产构建、单体后端和真实 Chrome。演示使用隔离账号、示例站点和可重复的模型响应，正式工作台继续读取业务数据。

### 从一句话开始

描述要制作的页面，或从快捷模板开始。登录后按 `Ctrl + Enter` 或 `⌘ + Enter` 创建应用，首页选择的模式会带入工作台。

> 每日习惯追踪与每周进度表，展示今日清单和完成率。

![手机和桌面端都可从创作台输入需求、切换模式](docs/screenshots/agent-home.png)

### 选择生成模式

| 模式 | 检查和修复 | 建议场景 |
| --- | --- | --- |
| 快速生成 · `FAST` | 默认模式，只生成一次，检查通过后保存 | 微调样式和文案 |
| 智能修复 · `SMART` | 把可修复的入口、引用或编译问题反馈给开发 Agent | 多文件网页和 Vue 工程 |
| 双 Agent · `TEAM` | 在程序检查后增加独立源码审查，按具体问题修复并复审 | 新增交互和修改关键功能 |

智能修复和双 Agent 模式最多自动修复两次。每次修复都重新检查，只有最终通过的候选能生成版本。额外的开发、工具续写和审查可能增加模型用量。双 Agent 会把经过筛选的源码片段发送给所选模型，详见[模型设置与数据使用](docs/model-settings.md#适用范围)。

### 从需求到验收

> 给今日清单加一个「仅看待办」开关，再次点击可以显示全部。

首轮生成了按钮，但漏掉了点击事件。审查 Agent 给出反馈后，开发 Agent 在同一次任务里修复。工作台展示当前阶段和原因，预览继续保留 V1。可以在开发或审查阶段停止生成。

![自动修复期间仍可查看上一工作版本](docs/screenshots/agent-repair.png)

复审通过后，V2 的回复下方显示「修复 1 次」。在右侧点击筛选开关，可验证清单从四项变成一项，再恢复为四项。

![新增筛选开关的 V2 与运行报告入口](docs/screenshots/agent-workspace.png)

### 回看每一版的运行报告

从 AI 回复或历史版本打开「运行报告」，查看执行耗时、各轮检查、审查反馈和源码变更。模型返回用量时可以看到对应步骤的 Token 数。点击「对比 V1」核对实际修改内容。源码审查有取材上限，发布前仍应验证关键交互。

![V2 的八个执行步骤、两轮审查和源码变更](docs/screenshots/agent-report.png)

[查看协作时序图](docs/agent-harness.md#sequence) · [报告解读](docs/agent-harness.md#report) · [如何判断断线前是否已保存](docs/agent-harness.md#events)

### 对比和恢复历史版本

应用所有者可以选择任意两版并排预览，或逐行查看源码差异。另一个示例中，当前工作版本为 V5，选中的版本为 V2，线上为 V4。

![历史版本并排对比，左侧为 V5，右侧为 V2，线上仍为 V4](docs/screenshots/agent-versions.png)

选择「恢复到 V2」并确认后，新建的 V6 会沿用 V2 的内容。V3 至 V5 仍然可查，线上继续运行 V4。继续开发时，模型会沿着恢复来源读取有效对话。误操作可以撤销，满意后再单独部署。

[查看代码差异](docs/screenshots/agent-version-diff.png) · [手机端版本对比](docs/screenshots/agent-versions-mobile.png) · [恢复后的对话与版本关系](docs/agent-harness.md#lineage) · [升级与测试](docs/versions.md)

### 在手机上继续编辑

切换「对话」和「预览」时保留当前页面。在预览中打开编辑模式，点选元素后会自动回到对话，方便补充修改要求。

| 创作台 | 对话与版本回执 | 运行报告 |
| --- | --- | --- |
| ![移动端选择生成模式](docs/screenshots/agent-home-mobile.png) | ![移动端从 AI 回复打开报告](docs/screenshots/agent-workspace-mobile.png) | ![移动端复查协作过程](docs/screenshots/agent-report-mobile.png) |

### 账号与管理

| 登录 | 应用管理 |
| --- | --- |
| [![账号登录页面](docs/screenshots/login.png)](docs/screenshots/login.png) | [![检索应用和管理精选案例](docs/screenshots/admin.png)](docs/screenshots/admin.png) |

## 功能与技术

| 功能 | 实现 |
| --- | --- |
| 应用生成 | LangChain4j 根据需求选择单页 HTML、多文件网页或 Vue 工程 |
| 对话与预览 | 通过 SSE 接收生成内容，在预览区查看页面，选中元素后继续提出修改要求 |
| 驾驭工程 | 提供当前版本的有效上下文和受限工具，按工程类型检查产物，控制修复次数和任务超时 |
| 双 Agent 协作 | 开发端写候选，独立审查端只读源码节选，返回结构化结论。运行报告按生成版本保留 |
| 历史版本 | 为 HTML、多文件、Vue 应用保存源码与可预览产物，支持版本对比、恢复和撤销恢复 |
| 作品管理 | 保存应用与对话历史，提供源码下载、部署和精选案例展示 |
| 管理后台 | 管理用户和应用，配置精选应用，按消息类型、用户或应用查询对话 |
| 存储与监控 | MyBatis-Flex 访问 MySQL，Redis 保存会话，Prometheus 与 Grafana 展示模型调用指标 |

## 本地启动

以下步骤从仓库根目录启动单体后端和前端。需要 JDK 21、Maven 3.9、Node.js 22.12 或更新版本、MySQL 8 和 Redis。

1. 在新环境中执行 [建表脚本](CodeGenesis-backend/sql/create_table.sql)，创建 `codegenesis` 库及表结构。旧版数据库请先备份，按[版本升级说明](docs/versions.md#升级已有实例)完成迁移。
2. 已有 Redis 可直接使用，也可在项目根目录运行 `docker compose -f docker/docker-compose.yml up -d`。
3. 在启动后端的进程中设置下表中的环境变量。请勿把真实凭据写入仓库或前端环境文件。
4. 启动后端，在另一个终端启动前端。

| 环境变量 | 用途 |
| --- | --- |
| `MYSQL_USERNAME`、`MYSQL_PASSWORD` | 必填。连接本机 MySQL，可用 `MYSQL_URL` 指定其他 JDBC 地址 |
| `CODEGENESIS_PASSWORD_SALT` | 必填。新环境使用随机值并妥善保存。复用已有用户时须与原值一致，单体和用户服务使用相同值 |
| `CODEGENESIS_VERSION_ROOT` | 单体后端快照与私有运行报告目录，默认 `.version-store`。使用独立持久化目录，与数据库一起备份 |
| `DASHSCOPE_API_KEY` | 可选的服务器默认密钥，供单体后端路由、应用生成和图像生成使用 |
| `CODEGENESIS_MODEL_MASTER_KEY` | 加密个人模型设置。多实例需配置同一个独立的 Base64 编码的 32 字节随机值 |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD` | 默认连接本机 6379 端口，无密码 |
| `CODEGENESIS_INITIAL_PASSWORD` | 管理员创建用户时需要，至少 8 位。未配置时仍可自行注册 |
| `PEXELS_API_KEY` | 图片搜索功能需要 |
| `COS_HOST`、`COS_REGION`、`COS_BUCKET`、`COS_SECRET_ID`、`COS_SECRET_KEY` | 对象存储和截图上传需要 |

登录后可在账号菜单的「AI 模型设置」中改用自己的模型。服务器默认密钥仅在后端配置。使用云端密钥管理时，允许密钥用于官方域名 `dashscope.aliyuncs.com`。更改后重启后端，切勿将密钥放进 `VITE_*` 变量。未设置任何密钥时仍可启动、登录和浏览已有应用，模型路由和生成会提示配置问题。出现“拒绝访问”时，依次核对服务区域、密钥权限和当前模型授权。

后端在项目根目录执行以下命令。

```sh
cd CodeGenesis-backend
mvn spring-boot:run
```

前端在另一个终端从项目根目录启动。

```sh
cd CodeGenesis-frontend
npm ci
npm run dev
```

访问 [前端首页](http://localhost:5173/) 和 [后端健康检查](http://localhost:8123/api/health/)。开发服务器将 `/api` 请求转发至本机 8123 端口。

## 项目结构

- [单体后端](CodeGenesis-backend/src/) 包含应用生成、用户管理、对话历史和部署等主要逻辑。
- [前端](CodeGenesis-frontend/) 包含创作台、对话与预览、应用编辑、账号和管理页面。路由、交互及构建说明见 [前端文档](CodeGenesis-frontend/README.md)。
- [基础服务](docker/docker-compose.yml) 提供本地 Redis。[数据库脚本](CodeGenesis-backend/sql/create_table.sql) 只包含表结构。
- [微服务示例](CodeGenesis-backend/CodeGenesis-microservice/) 未接入本次版本管理与双 Agent 编排。该示例包含用户、应用、截图等模块。运行时需要 Nacos，可用 `NACOS_ADDRESS` 设置注册地址，模型服务还需要 `DEEPSEEK_API_KEY`。
- [生产配置示例](CodeGenesis-backend/src/main/resources/application-prod-sample.yml) 中的接口文档账号使用 `DOCS_USERNAME` 和 `DOCS_PASSWORD`。部署前请按实际域名调整跨域配置。

## 验证

| 工作目录 | 命令 | 检查内容 |
| --- | --- | --- |
| `CodeGenesis-frontend` | `npm run build` | Vue 和 TypeScript 类型检查、Vite 生产构建 |
| `CodeGenesis-backend` | `mvn "-Dtest=CodeParserTest,CodeGenesisApplicationTests,WebScreenshotUtilsTest" test` | 代码解析、应用上下文和网页截图，需安装 Chrome |
| `CodeGenesis-backend` | `mvn "-Dtest=AiModelAccessTest,DashScopeClientTest,PersonalModelTest,ModelSettingsServiceTest,ModelSettingsControllerTest" test` | 本地模拟接口验证个人和默认模型、密钥加密、流式请求及错误处理，无需真实密钥 |
| `CodeGenesis-backend` | `mvn "-Dtest=SnapshotStoreTest,VersionModelTest" test` | 快照校验、去重、文件过滤、源码差异与模型工具调用 |
| `CodeGenesis-backend` | `mvn "-Dtest=DevelopmentStreamTest,CodeReviewerTest,VueProjectBuilderTest" test` | 流式用量与迟到回调、审查材料与判定协议、构建错误分类 |
| `CodeGenesis-backend/CodeGenesis-microservice` | `mvn package` | 构建微服务模块 |

[双 Agent 回归步骤](docs/agent-harness.md#verify)给出了测试专用前端构建、环境开关和 15 个测试类的打包命令。本次两轮各通过 63 项，包含 21 项[版本集成测试](docs/versions.md#回归测试)。测试使用本地 MySQL、Redis、真实 Spring Boot 和 Chrome，覆盖审查退回、修复、停止、重复请求、版本恢复、源码下载及部署。Vue 用例实际执行 npm 和 Vite。

[验收记录与测试边界](docs/agent-harness.md#proof)说明了哪些行为由浏览器验证，哪些使用测试替身。没有调用真实付费模型或外部对象存储。Vue 构建仍在主机执行，面向不受信任的用户开放之前，应先隔离构建环境，详见[部署检查](docs/agent-harness.md#scope)。
