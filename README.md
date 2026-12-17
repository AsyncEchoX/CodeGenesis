# CodeGenesis

[个人 AI 模型设置与密钥管理](docs/model-settings.md)

CodeGenesis 是一个用自然语言创建网页应用的平台。输入需求后，可以边生成边预览，选中页面元素继续修改，随时对比和恢复历史版本，最后部署应用或下载源码。

**Spring Boot 3 · Java 21 · LangChain4j · Vue 3 · TypeScript · MySQL · Redis**

[快速启动](#本地启动) · [历史版本](#对比和恢复历史版本) · [功能与技术](#功能与技术) · [项目结构](#项目结构) · [验证](#验证)

> **已有单体数据库升级提示**　请先备份，按[升级说明](docs/versions.md#升级已有实例)在目标库执行一次[增量脚本](CodeGenesis-backend/sql/upgrade_versions.sql)。新建数据库只需使用建表脚本。

## 界面预览

以下截图来自 [CodeGenesis 前端](CodeGenesis-frontend/) 的生产构建。截图时使用隔离的演示账号、应用列表、对话和示例网页，运行项目时页面从后端读取数据。

### 从一句话开始

直接描述想做的页面，或选择博客、企业官网、商城、作品展示模板再修改。登录后按 `Ctrl + Enter` 或 `⌘ + Enter` 即可创建应用。

> 做一个每日习惯追踪页面，包含今日清单、完成率和每周进度柱状图。

![输入需求并选择快捷模板](docs/screenshots/home.png)

### 在对话中修改页面

左侧保留需求和修改记录，右侧实时预览应用。每条已保存的回复都可以直接打开对应版本，较长的代码块按需展开。示例把每周进度改成了柱状图，用深绿色标记今天。

![工作台左侧为需求对话，右侧是每日习惯追踪应用](docs/screenshots/workspace.png)

### 对比和恢复历史版本

每次成功生成都会保存一个版本。应用所有者可以从工作台的「历史版本」或某条 AI 回复进入，选择任意两版并排预览，或逐行查看源码差异。

![历史版本并排对比，左侧为 V5，右侧为 V2，线上仍为 V4](docs/screenshots/versions.png)

图中选择「恢复到 V2」并确认后，新建的 V6 会沿用 V2 的内容。V3 至 V5 仍然可查，线上继续运行 V4。误操作可以撤销，满意后再单独部署。

[查看代码差异截图](docs/screenshots/version-diff.png) · [查看手机端截图](docs/screenshots/versions-mobile.png) · [使用、升级及测试说明](docs/versions.md)

### 在手机上继续编辑

切换「对话」和「预览」时保留当前页面。在预览中打开编辑模式，点选元素后会自动回到对话，方便补充修改要求。

| 创作台 | 对话 | 预览 |
| --- | --- | --- |
| ![移动端输入需求和选择模板](docs/screenshots/home-m.png) | ![移动端查看对话](docs/screenshots/workspace-m.png) | ![移动端预览生成的应用](docs/screenshots/preview-m.png) |

### 账号与管理

| 登录 | 应用管理 |
| --- | --- |
| [![账号登录页面](docs/screenshots/login.png)](docs/screenshots/login.png) | [![检索应用和管理精选案例](docs/screenshots/admin.png)](docs/screenshots/admin.png) |

## 功能与技术

| 功能 | 实现 |
| --- | --- |
| 应用生成 | LangChain4j 根据需求选择单页 HTML、多文件网页或 Vue 工程 |
| 对话与预览 | 通过 SSE 接收生成内容，在预览区查看页面，选中元素后继续提出修改要求 |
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
| `CODEGENESIS_VERSION_ROOT` | 单体后端版本目录，默认 `.version-store`。使用独立持久化目录，与数据库一起备份 |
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
- [微服务](CodeGenesis-backend/CodeGenesis-microservice/) 包含用户、应用、截图等模块。运行时需要 Nacos，可用 `NACOS_ADDRESS` 设置注册地址，模型服务还需要 `DEEPSEEK_API_KEY`。
- [生产配置示例](CodeGenesis-backend/src/main/resources/application-prod-sample.yml) 中的接口文档账号使用 `DOCS_USERNAME` 和 `DOCS_PASSWORD`。部署前请按实际域名调整跨域配置。

## 验证

| 工作目录 | 命令 | 检查内容 |
| --- | --- | --- |
| `CodeGenesis-frontend` | `npm run build` | Vue 和 TypeScript 类型检查、Vite 生产构建 |
| `CodeGenesis-backend` | `mvn "-Dtest=CodeParserTest,CodeGenesisApplicationTests,WebScreenshotUtilsTest" test` | 代码解析、应用上下文和网页截图，需安装 Chrome |
| `CodeGenesis-backend` | `mvn "-Dtest=AiModelAccessTest,DashScopeClientTest,PersonalModelTest,ModelSettingsServiceTest,ModelSettingsControllerTest" test` | 本地模拟接口验证个人和默认模型、密钥加密、流式请求及错误处理，无需真实密钥 |
| `CodeGenesis-backend` | `mvn "-Dtest=SnapshotStoreTest,VersionModelTest" test` | 快照校验、去重、文件过滤、源码差异与模型工具调用 |
| `CodeGenesis-backend/CodeGenesis-microservice` | `mvn package` | 构建微服务模块 |

[版本管理集成测试](docs/versions.md#回归测试)使用隔离的 MySQL、Redis、Spring Boot、Chrome 和前端生产构建，覆盖恢复、撤销、继续生成、源码下载、发布与异常恢复。模型回复及外部截图上传使用测试替身。版本功能目前接入单体后端。

页面验收覆盖 8 个路由，检查桌面、平板和最窄 320 px 的手机布局。注册、登录、会话恢复、退出和精选列表使用本地服务验证。生成流、可视化编辑、下载、部署弹窗及管理操作使用模拟接口验证前端行为，实际生成和发布还需配置对应服务。
