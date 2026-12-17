# CodeGenesis

用自然语言创建网页应用，在对话中修改、预览和审查代码。每次成功生成都会留下一个可对比、可恢复的版本。确认效果后再部署，或直接下载源码。

**Spring Boot 3 · Java 21 · LangChain4j · Vue 3 · TypeScript · MySQL · Redis**

[快速启动](#本地启动) · [Vue 构建沙箱](#vue-构建沙箱) · [双 Agent 协作](#选择生成模式) · [历史版本](#对比和恢复历史版本) · [个人模型设置](docs/model-settings.md) · [验证](#验证)

**项目实战讲解**　[驾驭工程与双 Agent 协作](docs/agent-harness.md) · [下载图文 PDF](docs/agent-harness.pdf)　这份讲解记录了引入沙箱前的实现。当前构建与测试方式见下文。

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

首轮生成了按钮，但漏掉了点击事件。审查 Agent 给出反馈后，开发 Agent 在同一次任务里修复。工作台展示当前阶段和原因，预览继续保留 V1。可以在开发、构建或审查阶段停止生成。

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
| Vue 构建沙箱 | 每轮在独立的断网容器中安装依赖和执行构建，检查产物后再进入审查或版本提交 |
| 双 Agent 协作 | 开发端写候选，独立审查端只读源码节选，返回结构化结论。运行报告按生成版本保留 |
| 历史版本 | 为 HTML、多文件、Vue 应用保存源码与可预览产物，支持版本对比、恢复和撤销恢复 |
| 作品管理 | 保存应用与对话历史，提供源码下载、部署和精选案例展示 |
| 管理后台 | 管理用户和应用，配置精选应用，按消息类型、用户或应用查询对话 |
| 存储与监控 | MyBatis-Flex 访问 MySQL，Redis 保存会话，Prometheus 与 Grafana 展示模型调用指标 |

## 本地启动

以下步骤从仓库根目录启动单体后端和前端。需要 JDK 21、Maven 3.9、Node.js 22.12 或更新版本、MySQL 8 和 Redis。生成或重新构建 Vue 应用还需要 [Linux Docker 和本地沙箱镜像](#vue-构建沙箱)。开发平台前端、生成 HTML 和多文件网页可以独立进行。

1. 在新环境中执行 [建表脚本](CodeGenesis-backend/sql/create_table.sql)，创建 `codegenesis` 库及表结构。旧版数据库请先备份，按[版本升级说明](docs/versions.md#升级已有实例)完成迁移。
2. 已有 Redis 可直接使用，也可在项目根目录运行 `docker compose -f docker/docker-compose.yml up -d`。
3. 在启动后端的进程中设置下表中的环境变量。请勿把真实凭据写入仓库或前端环境文件。
4. 如需生成 Vue 应用，先按下文构建一次沙箱镜像。启动后端，在另一个终端启动前端。

| 环境变量 | 用途 |
| --- | --- |
| `MYSQL_USERNAME`、`MYSQL_PASSWORD` | 必填。连接本机 MySQL，可用 `MYSQL_URL` 指定其他 JDBC 地址 |
| `CODEGENESIS_PASSWORD_SALT` | 必填。新环境使用随机值并妥善保存。复用已有用户时须与原值一致，单体和用户服务使用相同值 |
| `CODEGENESIS_VERSION_ROOT` | 单体后端快照与私有运行报告目录，默认 `.version-store`。使用独立持久化目录，与数据库一起备份 |
| `CODEGENESIS_VUE_SANDBOX_IMAGE` | 预先构建或拉取的镜像，默认 `codegenesis-vue-sandbox:1`。必须带标签或 `@sha256:…` 摘要 |
| `CODEGENESIS_VUE_SANDBOX_PARALLELISM` | 单个后端实例最多同时运行的 Vue 构建数，默认 2，范围 1 至 8。名额用完时提示稍后重试 |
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

## Vue 构建沙箱

**从仓库根目录执行一次**。Windows 请将 Docker Desktop 切换至 Linux 容器。运行后端的账号需要能通过 Docker CLI 访问同一台引擎。使用启用 [seccomp](https://docs.docker.com/engine/security/seccomp/) 和 [cgroup v2](https://docs.kernel.org/admin-guide/cgroup-v2.html) 的环境，确认内存、交换空间、CPU 和进程数限制可用。

```sh
docker info --format '{{.OSType}} cgroup={{.CgroupVersion}} {{json .SecurityOptions}}'
docker build -t codegenesis-vue-sandbox:1 ./docker/vue-sandbox
docker image inspect codegenesis-vue-sandbox:1 --format '{{.Id}}'
```

镜像准备阶段需要联网下载基础镜像和[依赖清单](docker/vue-sandbox/package.json)中的包。实际处理项目时只使用本地镜像和离线缓存。**镜像缺失、Docker 停止或隔离自检失败时，Vue 构建终止，工作版本保持不变。** 后端不会自动拉取镜像，也没有在宿主机执行项目脚本的备用路径。

| 阶段 | 实际行为 |
| --- | --- |
| 传入源码 | 通过标准输入传递普通文件，过滤 `node_modules`、旧 `dist`、`.git`、`.npmrc`、`.env*` 和常见密钥文件。拒绝符号链接，不挂载宿主目录或 Docker 套接字 |
| 容器启动 | 每轮新建容器，仅有[回环网络](https://docs.docker.com/engine/network/drivers/none/)。使用 UID/GID 1000、只读根文件系统、空 capability 集合并禁止提权。读入源码前核验隔离条件 |
| 资源预算 | [容器上限](https://docs.docker.com/engine/containers/resource_constraints/)为 1.5 CPU、1 GiB 内存、禁用交换、128 个进程或线程。`/job` 与 `/tmp` 分别用 512 MiB 和 32 MiB 的 tmpfs，这些空间也会消耗内存额度 |
| 安装与构建 | npm 离线安装最多 300 秒，跳过安装钩子。仅显式运行 `build`，跳过 `prebuild` 和 `postbuild`，最多 180 秒。容器内总计时 500 秒，后端等待进程最多 510 秒 |
| 接收结果 | 只接收安装阶段生成的 `package-lock.json` 和新 `dist/`，校验路径、大小、重复文件和入口。每批源码或产物最多 5,000 个文件、128 MiB，单文件最多 32 MiB，返回锁文件另限 8 MiB |
| 历史版本 | 编译问题可按模式修复。超时、隔离失败或主动停止时放弃候选，停止信号会触发对应容器清理。已有完整快照可直接预览和恢复，首次导入旧 Vue 工程仍需构建 |

### 离线依赖与排查

- 新模板使用 Vue 3.5.47、Vue Router 4.6.5、Vite 7.3.8 和 `@vitejs/plugin-vue` 6.1.1。镜像同时预热部分旧版工具。工程须提供 `scripts.build`，输出 `dist/index.html`，建议 Vite 使用相对基址 `./`。
- 使用 npm 仓库的版本依赖。已有锁文件支持 v2/v3，下载地址须来自 `https://registry.npmjs.org/`。项目不支持本地路径、Git 依赖、工作区、`overrides` 或依赖安装脚本。具体行为见 [npm 离线配置](https://docs.npmjs.com/cli/v10/using-npm/config/#offline)与[脚本开关](https://docs.npmjs.com/cli/v10/using-npm/config/#ignore-scripts)。
- **离线缺包**时，先核对旧工程锁定的精确版本。需要额外依赖时，由管理员审查后修改镜像依赖清单，使用新标签重新构建，设置 `CODEGENESIS_VUE_SANDBOX_IMAGE` 后重启后端。保留旧镜像便于回退。生产环境建议固定已验证的镜像摘要。
- **隔离检查未通过**时，先在后端账号下核对 `docker context show`、上述 `docker info` 输出和资源限制，再执行下方真实容器测试。不要通过开放网络、授予特权或挂载用户项目来绕过检查。

请限制[对 Docker 引擎的访问](https://docs.docker.com/engine/security/)。生产环境建议使用独立构建主机，或经验证能执行全部限制的 [Rootless 引擎](https://docs.docker.com/engine/security/rootless/)。容器共享内核，构建隔离也不校验生成页面的浏览器行为。向外部用户开放时还应隔离预览域名、控制发布权限，并验证关键交互。

## 项目结构

- [单体后端](CodeGenesis-backend/src/) 包含应用生成、用户管理、对话历史和部署等主要逻辑。
- [共享构建器](CodeGenesis-backend/vue-sandbox/src/main/java/com/codegenesis/platform/core/builder/) 由单体后端和微服务的应用模块共同编译。[镜像与执行脚本](docker/vue-sandbox/) 只用于生成的 Vue 项目。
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
| `CodeGenesis-backend` | `mvn "-Dtest=SandboxFilesTest" test` | 文件协议、路径、大小、旧产物保护和 Docker 参数，无需启动容器 |
| `CodeGenesis-backend/CodeGenesis-microservice` | `mvn package` | 微服务打包、沙箱失败回执和停止后的迟到回调 |

### 使用真实容器测试

按上文准备好镜像，在后端目录执行。应在没有其他构建任务的独立测试引擎上运行，测试会比较执行前后的容器列表。

```powershell
$env:CODEGENESIS_VUE_SANDBOX_IT = "true"
mvn "-Dtest=SandboxFilesTest,VueSandboxIntegrationTest" test
```

### 验证双 Agent、版本管理和浏览器

先按[版本回归准备步骤](docs/versions.md#回归测试)设置专用的 `cg_version_test_` 测试库、Redis、会话命名空间及测试凭据，安装 Chrome 和匹配的驱动。以下命令从仓库根目录开始，使用同一个 PowerShell 终端。

```powershell
Set-Location CodeGenesis-frontend
npm ci
npm run build
npm run pure-build -- --base=/api/ --outDir ../CodeGenesis-backend/target/version-ui --emptyOutDir
Set-Location ../CodeGenesis-backend
$env:CODEGENESIS_VERSION_IT = "true"
$env:CODEGENESIS_VERSION_UI = "true"
$env:CODEGENESIS_VUE_SANDBOX_IT = "true"
$tests = @(
  'CodeParserTest','PlatformBugfixRegressionTest','SnapshotStoreTest',
  'VersionModelTest','VersionIntegrationTest','PersonalModelTest',
  'ModelSettingsControllerTest','ModelSettingsServiceTest','AiModelAccessTest',
  'DashScopeClientTest','WebScreenshotUtilsTest','CodeGenesisApplicationTests',
  'DevelopmentStreamTest','CodeReviewerTest','VueProjectBuilderTest',
  'SandboxFilesTest','VueSandboxIntegrationTest'
) -join ','
mvn "-Dtest=$tests" package
```

在 `target/surefire-reports/` 核对失败、错误和跳过计数。上述 17 个测试类覆盖容器自检、离线构建、并发隔离、取消与清理、编译失败后修复、版本恢复、审查、下载与部署。Vue 用例在真实容器里编译单文件组件，由 Chrome 验证预览。模型回复和外部截图上传使用测试替身，不消耗付费模型额度。
