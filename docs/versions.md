# 应用版本管理

面向 CodeGenesis 单体后端和独立前端。微服务及 LangGraph 演示工作流不写入这套历史记录。完整的执行时序和评审过程见[驾驭工程与双 Agent 协作](agent-harness.md#sequence)。

## 使用方式

1. 应用所有者打开工作台，点击「历史版本」。每次成功生成后，也可从对应的 AI 回复进入该版本。已保存的长代码回复可点击「展开代码」查看完整内容。
2. 左侧选择目标版本，右侧选择只读预览、页面对比、代码差异或运行报告。基准默认为当前工作版本，可另选。移动端从下拉框选择版本，点「基准」「选中」切换画面。
3. 确认「恢复到 V2」后，会在原有版本之后新建一版。比如工作版本为 V5 时，恢复得到 V6。可立即点「撤销恢复」得到 V7，其内容与 V5 相同。
4. 退出历史视图即可继续对话或下载。发布需要单独点击「部署」。即使 V4 在线上运行，恢复、撤销和继续编辑也不会改变 V4 的线上文件。

只有应用所有者能查看历史、差异和执行恢复。管理员或精选案例的访客不会因此获得额外的版本权限。应用名称、封面、权限、精选设置、线上地址和外部数据均不随版本恢复。历史预览保留静态站点文件，第三方接口和外链资源仍可能变化。

## 生成模式与运行报告

- 输入框旁可选快速生成、智能修复和双 Agent。默认的快速生成只尝试一次。智能修复按程序检查结果修改候选，双 Agent 增加只读源码审查，两种模式最多各进行三轮开发。程序检查和独立审查共用两次修复机会。
- 从 AI 回复打开「运行报告」，查看当前生成版本的阶段、耗时、变更文件数、审查范围和反馈。上一工作版本已载入时，点击「对比」可直接查看差异。报告中的用量仅在模型提供完整数据时显示。
- 对话展示当前阶段和最近的退回原因。等待期间保留原预览。停止、失败或超时未提交时，当前版本与线上版本保持不变。恢复和导入没有新的模型调用记录，可从恢复来源查找原始报告。
- 运行报告在私有版本根目录的 `apps/<appId>/reports/<operationId>.json` 中。内容完全相同的成功版本也能保留各自的报告。报告不打包进下载、预览或发布文件。旧版本没有报告时仍可对比和恢复。

[版本提交事务](agent-harness.md#commit) · [并发与重复请求](agent-harness.md#concurrency) · [停止任务](agent-harness.md#cancel) · [报告示例](agent-harness.md#report)

## 升级已有实例

本次驾驭工程和双 Agent 升级复用已有版本表。已经完成版本迁移的实例只需沿用原数据库和版本目录，确保运行用户有权限创建和写入报告目录，再更新前后端。

先暂停生成、发布等写操作，备份 MySQL 及后端工作目录中的 `tmp/code_output`、`tmp/code_deploy`、已有版本存储目录。确认目录所在磁盘可用空间充足。以下命令从仓库根目录在 MySQL 客户端中执行，请使用实际的单体数据库名称。

```sql
USE codegenesis;
SHOW COLUMNS FROM app LIKE 'currentVersionId';
```

- **已存在旧表且未升级**时，执行一次 `SOURCE CodeGenesis-backend/sql/upgrade_versions.sql;`。需要 DDL 权限。脚本的 ALTER 会独立提交，中途失败先核查已完成步骤，不可盲目重复执行。
- **新环境**直接使用 `SOURCE CodeGenesis-backend/sql/create_table.sql;`，无需再执行升级脚本。
- **已升级**的实例确认 `app` 的三个新字段、`chat_history.operationId`、`app_version` 和 `app_version_operation` 均存在，跳过 DDL。

将 `CODEGENESIS_VERSION_ROOT` 指向独立的持久化目录，默认是后端工作目录下的 `.version-store`。该目录不得位于公开静态目录或其父级，不要将它加入源码仓库或通过反向代理直接提供下载。MySQL 和版本文件需要一致备份。部署新后端和前端时确保只由一个版本的后端负责写入。

旧应用可在工作台点击「建立初始版本」，导入旧的 `tmp/code_output/{codeGenType}_{appId}`。单体后端在首次新写入前也会检查并导入已有目录。Vue 从源码副本重新构建，需要 Node.js、npm 和对应依赖。若导入失败，请修复缺失文件或构建环境再重试，原目录保持原样。只能从接入时的可用文件建立 V1，无法从旧聊天推断更早版本。若既有发布目录与 V1 文件不一致，显示「线上版本未知」，下次发布成功后会记录确切版本。

回退旧版后端之前，应独立导出最新工作版本，核对旧版使用的源码及构建目录。旧程序不会读取新版数据库指针。

## 版本如何保存

- 每次生成任务在独立目录中执行。文本模式每轮重新解析完整输出并验证入口。Vue 在上次源码的可写副本中修改，修复时仅保留待修的源码，在另一份干净的构建目录运行 npm。完成后保存源码、锁文件与静态站点。工作台只在收到 `version-saved` 或查到已提交的结果后更新版本。
- 快照按应用分区。规范化文件清单和 SHA-256 摘要决定存储键。文件相同的成功生成仍有独立版本号，完全相同的快照可复用。依赖目录、缓存、私有环境文件和常见密钥文件不进入快照。源码或预览各限制 5,000 个文件、128 MiB 总大小、32 MiB 单文件。不自动淘汰已提交的历史，请监控磁盘用量。
- 源码对比按「基准 → 选中」计算。使用纯文本渲染增删行，二进制、非 UTF-8、超过 256 KiB 或 5,000 行的文件仅展示摘要，大范围变化还受计算量限制。编译产物不参与逐行对比。
- 恢复不调用模型或构建工具。系统校验文件，在新记录中复用目标快照并移动工作指针。此前的聊天仍能查看，后续 AI 根据恢复来源回溯有效的成功对话及对应源码，不加载被撤销的指令。
- 同一应用的生成、导入、部署和恢复互斥。操作号用于重试去重，预期工作版本用于识别其他窗口抢先提交的更改。写入租约每 30 秒续期，过期操作会被回收。失败后工作指针不变。部署从当前快照复制已验证的预览文件，既有站点目录在切换时先备份，未完成的切换可以根据操作状态回退。
- 新快照移出暂存区前，操作表会记录待提交的快照键。提交成功后清空该字段。失败、取消或过期超过 24 小时的操作会进入每小时一次的清理检查。清理时会锁定应用，跳过正在写入的应用，并复查所有历史版本的引用。仍被任一版本使用的快照会保留。
- 历史预览使用 10 分钟只读临时地址，页面和资源都需同一授权，浏览器以受限 iframe 打开。请勿对外分享临时链接。过期或服务重启后点击预览栏的刷新按钮。当前授权缓存保存在单体进程内，多实例需要统一授权缓存或配置会话黏性。
- 版本文件隔离用于防止相互覆盖。Vue 的构建仍使用当前主机上的 npm，面向外部用户开放前应将构建放到资源受限、无宿主机私有数据的独立执行环境。

## 接口

全部业务 ID 使用字符串，版本号为整数。以下为相对 `/api` 的路径。

| 方法 | 路径 | 参数或用途 |
| --- | --- | --- |
| GET | `/app/chat/gen/code` | appId，message，可选 mode（FAST、SMART、TEAM）、expectedCurrentVersionId 和 requestId。返回 SSE |
| GET | `/app/version/list` | appId，beforeVersionNo，pageSize。返回工作版、线上版、分页历史和操作状态 |
| POST | `/app/version/baseline` | appId。为已有应用导入首版 |
| GET | `/app/version/diff` | appId，fromVersionId，toVersionId |
| GET | `/app/version/diff/file` | 对比参数和清单返回的 fileKey |
| POST | `/app/version/preview` | appId，versionId。返回受限入口和有效期 |
| POST | `/app/version/restore` | appId，targetVersionId，expectedCurrentVersionId，requestId |
| GET | `/app/version/operation` | appId，requestId。断线或超时后核对结果 |
| GET | `/app/version/report` | appId，versionId。返回生成任务的运行报告，无报告时为空 |
| POST | `/app/version/cancel` | JSON 请求体含 appId 和 requestId。只停止指定的生成，返回操作终态 |

SSE 的 `generation-progress` 携带 `report` 进度快照。每次进入新开发轮次，应清空上一轮累积的 `d` 文本。成功生成时依次返回 `version-saved`（含 `operationId`、`versionId`、`versionNo`）和 `done`，失败时返回 `business-error`。客户端通过历史接口刷新预览，断线后用操作接口查询原请求的 `state`、`resultVersionId` 和 `resultVersionNo`。单独收到进度或 `done` 都不足以确认保存。若停止与提交同时发生，以操作终态为准。

原生成与部署接口支持附加 `expectedCurrentVersionId` 和 `requestId`。首次没有版本时传 `"0"`。同一次尝试沿用原请求号，更换模式、修改参数或重新发起操作时换新号。请求号使用 8 至 72 位字母、数字、短横线或下划线。40901 表示版本已变化，40902 表示应用忙，40903 表示请求号冲突，40904 表示快照不完整，40905 表示超出限制，40906 表示已停止生成。

## 回归测试

快照、源码审查和开发流单元测试可在后端目录执行 `mvn "-Dtest=SnapshotStoreTest,VersionModelTest,DevelopmentStreamTest,CodeReviewerTest,VueProjectBuilderTest" test`。其余版本测试按需启用，使用本机隔离 MySQL、Redis 和临时存储，模型及外部截图上传由测试替身提供，不需要模型计费。

1. 创建以 `cg_version_test_` 开头的独立测试库。将建表脚本开头的建库和选库语句改为测试库名称后在该库初始化。不要将测试配置指向日常或生产数据库。
2. 设置 `MYSQL_URL` 指向上述独立测试库，并设置 `MYSQL_USERNAME`、`MYSQL_PASSWORD`、`CODEGENESIS_PASSWORD_SALT`、测试用 Redis 及独立的 Spring Session 命名空间（`SPRING_SESSION_REDIS_NAMESPACE`）。使用 JDK 21。
3. 在前端安装依赖并为内嵌服务器生成测试专用构建，运行下列命令。项目正常构建仍用 `npm run build`。
4. 确保 Chrome 与匹配的 ChromeDriver 可用。在同一测试终端启用集成测试。仅需要后端接口测试时可省略 `CODEGENESIS_VERSION_UI` 和前端构建。

```powershell
Set-Location CodeGenesis-frontend
npm ci
npm run pure-build -- --base=/api/ --outDir ../CodeGenesis-backend/target/version-ui --emptyOutDir
Set-Location ../CodeGenesis-backend
$env:CODEGENESIS_VERSION_IT = "true"
$env:CODEGENESIS_VERSION_UI = "true"
mvn "-Dtest=SnapshotStoreTest,VersionModelTest,DevelopmentStreamTest,CodeReviewerTest,VueProjectBuilderTest,VersionIntegrationTest" test
```

浏览器检查使用真实工作台和后端，演示站点位于测试资源目录。截图输出到后端 `target/visual-checks/`。Vue 用例会实际执行 npm 和 Vite，包含一次故意失败的构建，最终以测试报告为准。浏览器还检查了双 Agent 自动修复、预览内筛选开关、移动端运行报告和跨标签页停止。参见[本轮完整验证命令](agent-harness.md#verify)和[验收记录](agent-harness.md#proof)。
