# CodeGenesis 驾驭工程与双 Agent 协作

**从一次需求到一个可恢复的工作版本**

「仅看待办」按钮已经出现在页面上，点击却没有反应。HTML 检查顺利通过，负责审查的 Agent 找到了缺失的点击事件。开发 Agent 修复后再次送审，用户最终只看到 V1 和 V2。

![第二次生成完成后的工作台。回复下方显示审查通过、修复一次，右侧应用已带有筛选按钮](screenshots/agent-workspace.png)

*图 1　左侧的「修复 1 次」属于 V2 的生成过程。右侧预览来自最终通过检查的文件。*

本文围绕这个案例讲解任务编排、工具权限、自动修复、版本提交、取消与回滚。面向使用工作台的产品人员、接手代码的开发者，以及准备项目演示的同学。

[源代码基准 `277b1d5`](https://github.com/jcp05204-sudo/CodeGenesis/commit/277b1d53ef9bee18ea1e25b0973add29ba2f499c) · [项目仓库](https://github.com/jcp05204-sudo/CodeGenesis) · [使用与验证](#verify)

截图取自独立测试账号和真实浏览器。演示站点及模型响应来自可复现的测试场景，图中耗时不能用来估算线上性能。

<a id="guide"></a>

## 怎样读这次改进

**驾驭工程（Harness Engineering）在这个项目里承担三件事。** 它为模型提供准确的起点，限制本轮能做的动作，再用程序检查和独立审查决定候选代码能否进入历史。

开发 Agent 负责写代码，审查 Agent 负责提出有依据的缺陷。两者都没有权限直接移动工作版本或线上版本。决定保存的是后端的版本服务。

| 阅读目的 | 推荐路线 |
| --- | --- |
| 现场演示 | [案例](#case) → [模式选择](#modes) → [运行报告](#report) → [演示步骤](#demo) |
| 跟读一次后端请求 | [职责划分](#architecture) → [时序图](#sequence) → [模型配置](#models) → [开发上下文](#memory) |
| 理解质量控制 | [页面检查](#checks) → [Vue 构建](#build) → [审查材料](#evidence) → [判定协议](#verdict) → [修复预算](#budget) |
| 理解版本管理 | [存储布局](#storage) → [提交事务](#commit) → [恢复后的分支](#lineage) → [并发去重](#concurrency) |
| 接手工作台 | [停止与超时](#cancel) → [流式事件](#events) → [前端状态](#frontend) → [用量与耗时](#usage) |
| 自己跑通 | [接口契约](#api) → [启动和升级](#setup) → [测试](#verify) → [验收证据](#proof) → [故障排查](#diagnostics) → [部署边界](#scope) |

### 全文使用同一组术语

- **任务**对应一次用户请求。相同请求的重放和内部修复都沿用同一个操作身份。
- **轮次**指一次开发输出及其后续检查。只有通过程序检查的轮次才可能进入独立审查。
- **候选**是当前轮次的待验收文件。**快照**包含已校验的源码、预览文件和清单。
- **版本**是一条提交记录。它可以与其他版本复用同一个快照。**发布**单独决定用户在线上访问哪份内容。

源码链接固定到本次功能提交。节选仅去掉共同缩进。图中的 V1、V2 是版本序号，接口里的 `versionId` 必须使用后端返回的主键。

<a id="case"></a>

## 01　一个按钮为什么经历了两轮开发

先创建「每日习惯追踪与每周进度表」，确认清单里有四项习惯，其中三项已完成。第一版 V1 已经可用。接着在工作台选择「双 Agent」，发送下面的修改需求。

> 给今日清单加一个「仅看待办」开关，再次点击可以显示全部。

![审查发现按钮缺少点击事件，第二轮正在自动修复。右侧继续显示 V1](screenshots/agent-repair.png)

*图 2　左侧说明为什么重试。右上方「当前 V1 · 通过后更新」说明预览仍然可用。*

第一轮输出里有按钮，页面标签完整，也没有缺失的本地脚本文件。因此程序检查通过。审查 Agent 收到需求和候选源码，指出按钮缺少点击事件，给出隐藏与恢复两个验收条件。

第二轮开发拿到这条反馈，补齐点击处理。系统重新执行检查和审查，随后才保存 V2。用户在预览中点击按钮，应该只看到「傍晚散步」。再次点击「显示全部」，清单应恢复四项。

这个场景有两个独立的验证层。测试使用预设的审查回复稳定复现退回路径，Chrome 再真实点击按钮并数出可见条目。只有后者能够证明示例中的交互确实运行了。

[VersionIntegrationTest.java · L321-385](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L321-L385) · [VersionBrowser.java · L127-202](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionBrowser.java#L127-L202)

<a id="modes"></a>

## 02　按任务风险选择生成模式

首页和工作台输入框左下角使用同一个选择器。创建应用时选定的模式会用于首次自动发送，继续编辑时可以调整。选项保存在当前标签页，按账号和应用分开，浏览器禁用会话存储时用内存维持本页选择。

![工作台输入框的快速生成、智能修复、双 Agent 选择菜单](screenshots/agent-modes.png)

*图 3　选择器会提示额外模型开销。默认选项为快速生成，旧客户端省略模式也会走这条路径。*

| 适用情况 | 模式 | 开发轮次 | 通过条件 |
| --- | --- | --- | --- |
| 微调文案或样式 | 快速生成 `FAST` | 1 | 程序检查通过 |
| 可能出现路径或编译问题 | 智能修复 `SMART` | 至多 3 | 程序检查通过 |
| 修改交互或关键页面 | 双 Agent `TEAM` | 至多 3 | 程序检查和独立审查都通过 |

三种模式共用版本锁、文件检查和提交事务。双 Agent 使用独立的模型调用，有额外的输入、输出和等待成本。Vue 还可能产生多次工具往返，因此「三轮」不能当成「最多三次计费请求」。

[GenerationMode.java · L7-26](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/GenerationMode.java#L7-L26) · [GenerationModePicker.vue · L13-39](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/components/version/GenerationModePicker.vue#L13-L39) · [generation.ts · L34-47](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/utils/generation.ts#L34-L47)

<a id="architecture"></a>

## 03　谁能写文件，谁能决定保存

本次接入单体后端的正式生成入口，沿用 Spring Boot、Reactor、LangChain4j 和已有版本服务。`VersionGeneration.Run` 负责安排顺序和检查结果。双 Agent 的职责由调用方式、可见数据和工具权限共同落实。

```mermaid
flowchart TB
    UI["Vue 工作台"] -->|需求与模式| RUN["VersionGeneration.Run"]
    RUN -->|当前版本与有效对话| DEV["开发 Agent"]
    DEV -->|写入本轮目录| GATE["程序检查与 Vue 构建"]
    GATE -->|候选源码节选| REV["审查 Agent"]
    REV -->|结构化结论| RUN
    RUN -->|通过后封存| STORE["SnapshotStore"]
    STORE -->|快照键| DB["VersionLedger 事务"]
    DB -->|提交回执| UI
    classDef focus fill:#fff0e9,stroke:#d34221,color:#7c2918
    classDef ok fill:#ecfdf5,stroke:#13805a,color:#12593f
    class RUN focus
    class DB ok
```

*图 4　双 Agent 模式的主要数据流。检查失败时由编排器决定是否再次开发。*

| 角色 | 允许的操作 | 受限之处 |
| --- | --- | --- |
| 开发 Agent | 生成完整文本，或用文件工具编辑 Vue 副本 | 无版本提交、恢复和发布工具 |
| 审查 Agent | 读取筛选后的材料，给出通过或修复建议 | 不持有工作目录和文件工具 |
| 程序编排器 | 控制顺序、校验、超时和重试 | 无权跳过当前版本与租约检查 |
| 版本服务 | 校验权限，更新工作指针与操作结果 | 发布需要另一次明确操作 |

[VersionGeneration.java · L98-119](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L98-L119) · [ToolManager.java · L54-61](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/ai/tools/ToolManager.java#L54-L61) · [AppController.java · L67-83](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/controller/AppController.java#L67-L83)

<a id="sequence"></a>

## 04　跟踪一次双 Agent 请求

每个订阅独享一个 `Run`，每次修复重新创建开发上下文。模型调用按顺序进行，审查所读的文件来自已经完成程序检查的候选目录。这样可以明确每条反馈对应哪一轮代码。

```mermaid
sequenceDiagram
    participant U as 工作台
    participant H as 编排器
    participant D as 开发
    participant R as 审查
    participant V as 版本服务
    U->>H: 请求 A · V1 · TEAM
    H->>V: 授权并预留操作 A
    V-->>H: 工作版和操作凭据
    H->>D: 载入 V1 与需求
    D-->>H: 第一轮候选
    H->>H: 检查入口与引用
    H->>R: 需求和候选源码
    R-->>H: REPAIR，按钮无处理函数
    H-->>U: 第 2 轮，显示审查反馈
    H->>D: 需求、原稿与反馈
    D-->>H: 修复后的完整候选
    H->>H: 再次检查
    H->>R: 修复后的源码
    R-->>H: PASS
    H->>V: 封存候选并提交一次
    V-->>H: V2 已提交
    H-->>U: 保存回执与 done
```

*图 5　一次操作里发生四次角色调用，只有最后一条提交路径会创建版本。普通输出和中间进度事件已简化。*

如果第一轮就通过，图中间的反馈与重试自然省略。如果第一轮没有通过程序检查，系统会先修复，节省一次无意义的审查调用。达到预算或审查服务不可用时，流程会终止。

[VersionGeneration.java · L69-87](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L69-L87) · [VersionGeneration.java · L212-228](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L212-L228)

<a id="models"></a>

## 05　同一账号，两份上下文

用户在账号菜单里选了个人模型。假设第一轮输出后，他在另一页切换了模型。若每次调用都重新查账号设置，生成和审查可能落到不同供应商上，甚至产生意料之外的费用。

### 一个任务只解析一次账号配置

```java
public Session openSession(CodeGenTypeEnum type, long actor) {
    var profile = modelSettingsService.find(actor);
    var chat = profile.map(PersonalModels::chat).orElse(chatModel);
    var stream = new DevelopmentStream(profile.map(p -> PersonalModels.stream(p, aiModelMonitorListener))
            .orElseGet(() -> platformStream(type)));
    return new Session((memory, root) -> build(type, memory, root, chat, stream), chat, stream);
}
```

[AiCodeGeneratorServiceFactory.java · L121-127](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/ai/AiCodeGeneratorServiceFactory.java#L121-L127)

有个人设置时，开发端使用该配置创建的流式客户端，审查端使用对应的普通对话客户端。中途修改设置影响下一次新任务。个人密钥失效会明确报错，系统不会偷偷改用平台密钥。

未设置个人模型时，开发沿用平台的普通流式或 Vue 推理流式配置，审查使用平台普通对话模型。它们由服务端分别配置，具体模型名可能不同。首次创建应用时的类型路由属于独立请求。

### 两种调用有不同的权限

开发端基于 `AiServices` 创建服务。Vue 工程会拿到限定在本轮 `source` 目录下的读、写、改、删、目录读取和退出工具。审查端只进行一次普通对话调用。

```java
response = model.chat(SystemMessage.from(INSTRUCTION), UserMessage.from(input));
```

[CodeReviewer.java · L61](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/CodeReviewer.java#L61)

审查请求只包含系统规则与序列化材料，不携带开发端聊天记忆、工具声明和文件句柄。两种角色可以使用同一底层模型，独立性来自不同上下文和权限。同一模型也可能在两种角色里犯相同错误，因此保留了程序检查和人工预览。

**源码验证。** 本地 HTTP 测试在开发与审查之间切换个人设置，逐项核对请求地址、模型、授权头和消息数量，再断言开发端的历史标记没有传给审查端。

[PersonalModelTest.java · L162-189](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/PersonalModelTest.java#L162-L189) · [AiCodeGeneratorServiceFactory.java · L140-155](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/ai/AiCodeGeneratorServiceFactory.java#L140-L155)

<a id="memory"></a>

## 06　开发 Agent 怎样知道该从哪一版改

假设保存过 V1、V2、V3，随后从 V1 恢复出 V4。聊天列表还保留 V2 和 V3 的记录。直接把列表最后几条交给模型，就可能把已经放弃的需求带回去。

### 先沿内容来源取对话

```java
Long cursor = app.head;
int remaining = 32_000;
while (cursor != null && seen.size() < 128 && seen.add(cursor) && turns.size() < 20 && remaining > 0) {
    Revision version = revision(app.id, cursor);
    if (version.restoredFromVersionId != null) {
        cursor = version.restoredFromVersionId;
        continue;
    }
```

[VersionLedger.java · L346-353](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L346-L353)

遇到恢复记录，游标跳转到 `restoredFromVersionId`。普通生成版本按 `previousVersionId` 继续回溯。每次读取对应操作的有效聊天记录，只有完整的两条消息才作为一组加入，并恢复成从旧到新的顺序。

这一段限制了上下文规模。最多检查 128 个版本，最多纳入 20 条消息，消息正文累计上限为 32,000 个 Java 字符。若最近一组文本已经超过预算，就停止向前查找。已访问版本集合也会阻止异常环路。

### 再让实际文件成为编辑依据

| 工程类型 | 本轮读到的内容 | 模型如何生成 |
| --- | --- | --- |
| 单页 HTML | 当前快照的 `index.html` | 输出完整页面 |
| 多文件 | 当前入口、样式和脚本中存在的文件 | 重新输出完整文件集 |
| Vue | 当前快照源码的可写副本 | 先读工程，再用受限工具修改 |

在文本模式下，单份种子文件超过 512,000 字节会触发限制。这个检查与聊天记录的字符预算相互独立。即使长对话没有载入，当前版本的实际文件仍能提供依据。

每轮开发使用新的、最多 28 条消息的内存窗口。前一轮的诊断与候选只作为临时修复材料，保存时只写用户需求和最终回复。失败操作的提示仍可在聊天列表查看，但没有成功版本指向它。

[VersionLedger.java · L343-366](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L343-L366) · [VersionGeneration.java · L273-288](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L273-L288) · [VersionGeneration.java · L152-168](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L152-L168)

<a id="checks"></a>

## 07　程序能确定什么

普通页面生成后，系统先按类型解析开发输出，再将结果写到任务工作区。单文件模式可以提取 HTML 代码块，多文件模式把页面、样式与脚本分别交给已有保存器。

```java
private static void saveText(String reply, CodeGenTypeEnum type, Path source) {
    var result = CodeParserExecutor.executeParser(reply, type);
    String html = result instanceof HtmlCodeResult single
            ? single.getHtmlCode() : ((MultiFileCodeResult) result).getHtmlCode();
    if (html == null || html.isBlank()) throw new CandidateRejected("缺少 HTML 入口，请按规定格式输出完整页面");
    CodeFileSaverExecutor.saveInto(result, type, source);
}
```

[VersionGeneration.java · L254-260](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L254-L260)

这里显式检查空入口。返回 `CandidateRejected` 表示候选代码存在可修复的问题。一般异常不会自动进入下一轮，例如读写磁盘失败、快照损坏或应用所有者发生变化。

### 用三份候选区分缺陷类型

| 开发输出 | 程序能否发现 | 后续行为 |
| --- | --- | --- |
| 页首出现 `<html>`，结尾缺少 `</html>` | 能。页面被截断 | 快速模式终止，其他模式按预算修复 |
| 入口引用 `style.css`，文件却没有生成 | 能。本地引用找不到 | 重新生成完整文件组 |
| 按钮没有绑定点击处理 | 通常不能。标记和路径均合法 | 双 Agent 继续核对交互要求 |

入口检查会识别明显的标签未闭合、残留代码围栏以及部分脚本和样式引用。以 `/` 开头的本地绝对路径不适合应用子目录预览，也会被拦下。外部 URL 的可用性、运行时发起的请求、所有 CSS 引用以及 JS 行为都需要额外验证。

### 为什么重试前清理文件

多文件用例首轮输出了一份样式，却引用了缺失的脚本。第二轮改为引用样式，但没有重新输出它。如果保留首轮的 `style.css`，第二轮就会误通过。测试要求第三轮真正输出一套自洽文件，最终源码只包含 `index.html`。

[SnapshotStore.java · L215-240](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/SnapshotStore.java#L215-L240) · [SnapshotStore.java · L137-147](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/SnapshotStore.java#L137-L147) · [VersionIntegrationTest.java · L754-767](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L754-L767)

<a id="build"></a>

## 08　Vue 用什么证明可以构建

Vue 工程有两个容易混淆的结果。源码决定下一次还能不能编辑，`dist` 决定当前能不能预览。平台把两者分开验证和保存。

```mermaid
flowchart LR
    A["当前源码"] -->|复制| B["编辑 source"]
    B -->|构建副本| C["npm 构建"]
    B -->|过滤| E["pending/source"]
    C -->|新 dist| F["pending/preview"]
    E --> G["生成清单"]
    F --> G
    classDef focus fill:#fff0e9,stroke:#d34221,color:#862d14
    class B,C focus
```

*图 6　构建在单独副本中执行。新生成的锁文件会复制回源码，供后续版本使用。*

```java
var result = builder.checkProject(build.toString());
if (!result.passed()) {
    if (result.repairable()) throw new CandidateRejected(result.message());
    throw new BusinessException(ErrorCode.OPERATION_ERROR, result.message());
}
Path lock = build.resolve("package-lock.json");
if (Files.isRegularFile(lock, NOFOLLOW_LINKS)) Files.copy(lock, input.resolve("package-lock.json"), StandardCopyOption.REPLACE_EXISTING);
site = build.resolve("dist");
```

[SnapshotStore.java · L156-163](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/SnapshotStore.java#L156-L163)

修复阶段保留模型刚编辑过的 Vue 源码，删除本轮的 `build` 与 `pending`，再次从源码创建干净副本。这样第二次构建不能沿用旧 `dist`，构建脚本对副本普通源码的临时改写也不会被当作用户修改保存。

### 区分源码问题与执行环境问题

- 缺少 `package.json`、缺少构建命令、依赖描述错误或编译失败，可以把限定后的诊断反馈给开发端。
- 依赖服务不可用、网络超时、权限不足、磁盘空间耗尽或 npm 无法启动，直接终止。错误分类基于退出结果及已知诊断特征，不能覆盖所有工具错误。
- 安装和构建的单次时间上限分别为 300 秒和 180 秒，同时受整次生成的时间预算约束。命令输出最多保留 16,384 个字符用于识别问题，报告只展示经过筛选的提示。

构建依然使用主机进程。目录分离能防止正常流程里的版本串写，不能隔离恶意构建脚本。公网运行需要单独的受限构建环境。

[VueProjectBuilder.java · L42-53](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/core/builder/VueProjectBuilder.java#L42-L53) · [VueProjectBuilder.java · L97-112](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/core/builder/VueProjectBuilder.java#L97-L112)

<a id="evidence"></a>

## 09　审查 Agent 到底看到了什么

独立审查最容易失效的做法，是只让审查者阅读开发者自己写的总结。这里从候选快照的源码目录提取材料。即使开发端说「按钮已可点击」，审查端仍能检查按钮和事件处理的实际实现。

### 输入材料有明确边界

```java
record Evidence(String requirement, String type, List<String> removed, Map<String, String> files,
                int omitted, List<String> truncated) {}
```

[CodeReviewer.java · L51-52](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/CodeReviewer.java#L51-L52)

| 成员 | 来源和作用 |
| --- | --- |
| `requirement`、`type` | 当前用户需求与工程类型 |
| `files` | 相对路径和候选源码节选。优先取新增、修改过的文件 |
| `removed` | 与工作版清单相比消失的可审查文件名，最多列出 24 个 |
| `omitted` | 有多少份候选源码文件未作为正文提供 |
| `truncated` | 哪些已读取的文件只提供了前面一段 |

先用两份源码清单的文件大小与哈希判断是否变化，再优先读取入口、主组件和脚本。单轮最多选 24 个文件，单个文件最多 18,000 个字符，源码正文读取总量不超过 48,000 个字符。该预算按文本长度计算，模型 Token 数还取决于具体分词方式。

### 两次筛选各自负责什么

快照复制时排除依赖目录、环境配置、常见私钥和缓存。审查阶段另用文件类型与路径规则排除二进制、隐藏路径及敏感文件名，检查真实路径仍在候选源码目录内，再对常见密钥模式做遮盖。

`omitted` 包括没有被发送的图片、锁文件和超出预算的内容。`truncated` 统计已提供部分正文的文件。这两项应分开看，不能从「审查通过」推断全仓每一行都被检查过。

**隐私边界。** 规则遮盖只能降低常见泄露风险。双 Agent 会把筛选后的代码发送给选定的模型服务，请勿在需求或应用源码中写入真实凭据与生产数据。

[CodeReviewer.java · L74-103](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/CodeReviewer.java#L74-L103) · [CodeReviewerTest.java · L47-71](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/CodeReviewerTest.java#L47-L71)

<a id="verdict"></a>

## 10　怎样把审查意见变成程序分支

程序只接受一个 JSON 对象。下面是筛选开关第一次审查的返回示例。

```json
{
  "verdict": "REPAIR",
  "summary": "筛选按钮尚未绑定点击事件",
  "issues": ["需要隐藏已完成项，并支持再次点击恢复全部习惯。"]
}
```

通过时必须明确给出 `"verdict":"PASS"`，并将 `issues` 设置为空数组。可以通过的结论和需要修复的结论都要有简短说明。

### 从输入结构排除歧义

```java
String decision = root.get("verdict").textValue();
boolean pass = "PASS".equals(decision);
var issues = root.get("issues");
if ((!pass && !"REPAIR".equals(decision)) || pass != issues.isEmpty() || issues.size() > 3) throw invalid();
var items = new ArrayList<String>();
items.add(clean(root.get("summary").textValue(), 180));
for (var issue : issues) items.add(clean(issue.textValue(), 200));
return new Verdict(pass, String.join(" · ", items), files, omitted, truncated, tokens);
```

[CodeReviewer.java · L122-129](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/CodeReviewer.java#L122-L129)

| 返回情况 | 编排器的处理 |
| --- | --- |
| `PASS` 且问题列表为空 | 允许进入封存 |
| `REPAIR` 且包含 1 至 3 条有效问题 | 有剩余预算时退回开发 |
| 结论与问题矛盾、字段不符、重复字段、尾部多一份 JSON | 终止本次操作 |
| 代码围栏、空摘要、超长文本、要求调用工具、返回被截断 | 终止本次操作 |
| 认证失败、限流、超时、网络故障 | 给出可操作的失败提示，不自动判通过 |

审查回复的原始长度上限为 4,096 个字符，结论最多 180 个字符，单条问题最多 200 个字符。通过解析后只保留整理过的简短说明、问题、覆盖统计和模型返回的用量。界面用文本插值展示意见。

如果模型不支持稳定的 JSON 输出，应先检查模型能力和服务配置。绕过检查会破坏双 Agent 模式对保存条件的承诺。

[CodeReviewer.java · L116-133](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/CodeReviewer.java#L116-L133) · [CodeReviewerTest.java · L25-42](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/CodeReviewerTest.java#L25-L42)

<a id="budget"></a>

## 11　为什么最多只修复两次

三轮开发是同一个上限。程序检查退回一次，审查再退回一次，就只剩最后一次开发机会。系统不会为两个阶段分别发放两次修复机会。

```mermaid
flowchart TB
    A["开发或修复"] --> B["程序检查"]
    B -->|通过 · 双 Agent| D["独立审查"]
    B -->|通过 · 其他模式| E["封存并尝试提交"]
    D -->|PASS| E
    B -->|可修复缺陷| F["检查剩余轮次"]
    D -->|REPAIR| F
    D -->|无效或不可用| G["终止并保留原版"]
    F -->|已用完| G
    F -->|可重试| H["带反馈重置候选"]
    H --> A
    classDef good fill:#ecfdf5,stroke:#13805a,color:#12593f
    classDef warn fill:#fff0e9,stroke:#d34221,color:#862d14
    class E good
    class F,G warn
```

*图 7　只有候选缺陷或有效的修复建议能进入重试分支。存储错误、权限失效和取消直接终止。*

```java
Flux<Event> repair(int round, String reply, String reason) {
    if (round >= mode.attempts()) {
        String message = round == 1 ? reason : "两次自动修复后仍未通过，请调整需求后重试";
        return Flux.error(new BusinessException(OPERATION_ERROR, message));
    }
    return Flux.defer(() -> develop(round + 1, reason, reply)).subscribeOn(Schedulers.boundedElastic());
}
```

[VersionGeneration.java · L230-236](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L230-L236)

每轮继续用最初的用户需求。文本模式会提供上轮候选的前 48,000 个字符，要求重新输出完整页面或文件组。Vue 模式直接读取当前工作区，并在副本上继续编辑。诊断被标记为不可信参考材料，不能更改模型角色和工具权限。

修复上限控制模型成本，也控制错误扩散。若连续三次仍然缺少交互，用户能拿到最后的原因并调整需求。此时原工作版本仍可用。

[VersionGeneration.java · L262-272](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L262-L272) · [GenerationMode.java · L8-19](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/GenerationMode.java#L8-L19)

<a id="storage"></a>

## 12　哪些文件会进入历史

按磁盘角色来读代码，一次需求可以分成「工作区」「候选」「正式快照」「运行报告」四类数据。下图省略了发布目录和旧版导入目录。

```text
CODEGENESIS_VERSION_ROOT/
  staging/<appId>/<operationId>/
    source/                    本次开发的工作副本
    build/                     Vue 的独立构建目录
    pending/
      source/                  过滤后的候选源码
      preview/                 已检查的候选站点
      manifest.json            源码与预览的有序文件清单
  apps/<appId>/
    snapshots/<snapshotKey>/
      source/
      preview/
      manifest.json
    reports/<operationId>.json
```

### 为什么检查和封存要分开

`checkCandidate` 在暂存目录生成清单并计算内容键。审查端读取的是这份候选的 `source`。被退回时只清理当前操作下的暂存产物，正式历史不受影响。

`promote` 先确认候选确实属于当前操作。若应用尚无同键快照，就登记 `pendingSnapshotKey`，再移动目录并校验结果。已有相同内容时直接校验复用，避免覆盖不可变快照。

```java
recordPending.accept(key);
try {
    Files.move(pending, dest, StandardCopyOption.ATOMIC_MOVE);
} catch (AtomicMoveNotSupportedException ex) {
    Files.move(pending, dest);
} catch (FileAlreadyExistsException ignored) {
    // An identical snapshot may survive an interrupted operation.
}
```

[SnapshotStore.java · L186-193](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/SnapshotStore.java#L186-L193)

### 同一份代码可以有两份运行报告

假设 V3 走快速模式，V4 走双 Agent 模式，两次最终内容完全一致。两个版本可以共用同一个快照键，但各自的操作编号不同。报告若按快照键保存，V4 会覆盖 V3 的执行证据。使用 `operationId` 就能保留两次不同的审查过程。

报告和快照放在同一私有版本根目录的不同子目录。预览、部署、源码下载均不会附带报告。

[SnapshotStore.java · L149-177](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/SnapshotStore.java#L149-L177) · [SnapshotStore.java · L242-269](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/SnapshotStore.java#L242-L269) · [VersionIntegrationTest.java · L798-815](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L798-L815)

<a id="commit"></a>

## 13　一次提交如何约束多个结果

正式保存发生在 `VersionLedger.commit`。进入事务前，候选已经通过所选模式的全部检查。事务会锁定应用行，再核对所有者、当前工作版本、活动操作与租约。

```java
private void check(Ticket t) {
    var current = authorized(app(t.app.id, true), t.app.owner);
    if (!Objects.equals(current.head, t.app.head) || !Objects.equals(current.active, t.op.id)
            || active(current) == null) throw new BusinessException(VERSION_STALE);
}
```

[VersionLedger.java · L267-271](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L267-L271)

### 在锁内完成关联

1. **写报告。** 已确认本次操作仍有效，才能将私有报告从暂存区移动到正式目录。报告写入失败会阻止版本提交。
2. **生成版本号。** 首次保存分配 V1，以后从当前版本的 `versionNo` 加一。插入记录时带上快照键、操作号、来源和创建者。
3. **写最终回复。** 用户消息在预留操作时写入，成功时只追加最后一次开发回复。中途的诊断、草稿和审查意见不会变成有效对话。
4. **更新指针。** 生成时移动 `currentVersionId`，保留原 `deployedVersionId`，同时清空 `activeOperationId`。
5. **完成操作。** 登记 `SUCCEEDED` 和结果版本，并清空待提交快照键。事务返回后，工作台才能收到 `version-saved`。

```java
db.update("""
        UPDATE app SET currentVersionId=?,deployedVersionId=?,activeOperationId=NULL,editTime=NOW()
        WHERE id=?
        """, id, baselineOnline ? Long.valueOf(id) : app.online, app.id);
success(t, id);
return revision(app.id, id);
```

[VersionLedger.java · L302-307](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L302-L307)

### 磁盘和 MySQL 怎样配合

数据库事务不能自动回滚已经移动的文件。系统依靠待提交快照键、报告清理和过期操作回收处理崩溃窗口。尚未提交且无任何历史引用的快照经过宽限期才会回收。读报告也必须先根据应用和版本查到已提交记录。

有两个明确的唯一性约束。`(appId, versionNo)` 防止同一应用重复编号，`operationId` 全局唯一，防止一个操作产生两条版本记录。内部重试没有调用第二次预留。

[VersionLedger.java · L281-310](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L281-L310) · [create_table.sql · L106-108](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/sql/create_table.sql#L106-L108)

<a id="lineage"></a>

## 14　回滚之后，下一次开发从哪里开始

假设工作版 V5 上的一项交互不适合手机，线上仍在使用 V4。你选择恢复到 V2，再让双 Agent 更新标题。整个过程中没有点部署。

```mermaid
flowchart LR
    A["V1"] --> B["V2 · 原内容"]
    B --> C["V3"]
    C --> D["V4 · 线上"]
    D --> E["V5"]
    E --> F["V6 · 恢复"]
    B -.->|内容来源| F
    F --> G["V7 · 新工作版"]
    classDef live fill:#ecfdf5,stroke:#13805a,color:#12593f
    classDef edit fill:#fff0e9,stroke:#d34221,color:#862d14
    class D live
    class F,G edit
```

*图 8　实线表示版本创建顺序。虚线表示恢复时复用的内容。线上指针保持在 V4。*

| 记录 | 上一个工作版本 | 恢复来源 | 复用或生成的内容 |
| --- | --- | --- | --- |
| V5 | V4 | 无 | V5 自己的快照 |
| V6 | V5 | V2 | 复用 V2 的快照 |
| V7 | V6 | 无 | 从 V2 的内容出发生成 |

```java
Revision target = ledger.revision(request.appId, request.targetVersionId);
store.read(request.appId, target.snapshotKey(), true);
return ledger.commit(t, "从 V" + target.versionNo() + " 恢复", target.snapshotKey(), null, false);
```

[VersionService.java · L169-171](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionService.java#L169-L171)

恢复只验证目标快照并新建记录，不触发模型或 Vue 构建。V6 也没有一份新的双 Agent 报告。打开运行报告会提示恢复来源，原审查意见仍归属于 V2。

### 三种视角会得到不同答案

- **查看历史**时可以看到 V1 至 V7，因为恢复没有删除任何旧记录。
- **生成 V7** 时按内容来源回溯，读取 V2 和更早的有效对话，避开 V3 至 V5 中已放弃的指令。审查 Agent 收到的是 V7 候选和新需求。
- **查看线上页面**时仍然是 V4。只有明确执行部署，系统才会更新线上指针。

V7 的报告统计与 V6 相比发生了哪些源码变更。若希望查看它相对于线上 V4 的效果，切换到页面对比或代码差异，再把基准改为 V4。

[VersionService.java · L161-173](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionService.java#L161-L173) · [VersionLedger.java · L350-354](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L350-L354) · [VersionService.java · L182-196](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionService.java#L182-L196)

<a id="concurrency"></a>

## 15　两个标签页同时修改会怎样

小陈在两个标签页打开同一个应用，两边都看到了 V2。第一个标签页提交请求 A，第二个标签页稍后提交 B。假设 A 先取得应用行锁。

| B 到达的时间 | 服务端看到的状态 | 结果 |
| --- | --- | --- |
| A 还在开发 | 有活动操作 | `40902`，提示稍后核对 |
| A 成功生成 V3 后 | B 的预期工作版本仍为 V2 | `40901`，要求刷新 |
| A 失败且已释放操作 | 工作版本仍是 V2 | B 可以正常开始 |

前端禁用按钮能减少重复点击。真正决定谁能改写工作版本的是 MySQL 事务。请求带上 `expectedCurrentVersionId` 后，系统可以识别在旧页面里发起的修改。新应用发送 `0` 表示预期没有工作版。兼容旧客户端时可以省略该参数，但会失去这次起点校验。

### 网络重放与新任务怎样区分

每个应用的 `requestId` 唯一。服务端用操作类型、模式、预期版本、目标版本和输入计算摘要。快速模式保留旧算法，升级后重放已有请求仍能命中。

```java
String scope = mode == GenerationMode.FAST ? kind : kind + "/" + mode;
String hash = SnapshotStore.hash((scope + ":" + expected + ":" + target + ":" + input).getBytes(UTF_8));
```

[VersionLedger.java · L153-154](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L153-L154)

同一个编号再次到达时，即使应用当前已经更新，也先检查原操作。

- **原请求已成功。** 返回原版本的保存回执。历史不增长，模型也不会再次执行。
- **请求内容发生改变。** 同一个编号从快速改为双 Agent 会得到 `40903`。用户明确开始另一项任务时应生成新编号。
- **原操作仍在执行。** 返回忙碌提示。查询原操作，等待终态即可。
- **原操作已失败或停止。** 返回对应错误。用户修改需求或决定重新尝试时再创建新编号。

`requestId` 支持 8 至 72 位英文字母、数字、下划线和连字符。建议客户端创建并保存 UUID。由服务器临时分配编号的旧请求，断线后很难主动找回最初的操作。

[VersionLedger.java · L150-174](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L150-L174) · [VersionGeneration.java · L70](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L70) · [VersionIntegrationTest.java · L218-242](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L218-L242)

<a id="cancel"></a>

## 16　点击停止后，迟到的结果怎么办

用户在开发或审查时点击「停止生成」。工作台把应用 ID 和当前请求号发给后端，等待服务端确认。请求号尤其重要，否则迟到的停止指令可能误伤后来的任务。

### 先确定最终状态，再中断本地工作

```java
var operation = operation(appId, requestId);
if (operation == null) throw new BusinessException(NOT_FOUND_ERROR, "未找到本次生成，请刷新后重试");
if (!"GENERATE".equals(operation.kind)) throw new BusinessException(PARAMS_ERROR, "只能停止生成操作");
if (!Objects.equals(current.active, operation.id)) return operation;
finishFailure(new Ticket(current, operation, null, false), null);
return operation(appId, requestId);
```

[VersionLedger.java · L258-263](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L258-L263)

停止和保存都要锁定同一个应用。如果停止先完成，操作变成 `CANCELLED`，活动指针清空，后到的模型结果无法通过提交检查。若保存已成功，停止请求会带回 `SUCCEEDED` 和结果版本，工作台按成功刷新。重复点击不会撤销已保存的版本。

本实例收到取消后通过 Reactor 信号结束订阅。若停止请求被分配到另一实例，数据库里的活动指针已经失效。原实例在续租时检查取消状态，结束本地工作。这个时间差不会给迟到结果新的提交权限。

### 四个时间值作用不同

| 时长 | 作用 | 到期后的处理 |
| --- | --- | --- |
| 30 秒 | 心跳调度的固定间隔 | 尝试续租并检查已取消的任务 |
| 3 分钟 | 单次租约长度 | 未续租的旧操作失去提交资格，等待回收 |
| 90 秒 | 单轮独立审查的等待上限 | 终止本次任务，保留工作版本 |
| 12 分钟 | 预留操作后的生成总预算 | 包括全部修复轮次，持续收到文字也不会重置 |

超时可能与提交同时发生。错误路径会重新读取操作终态，如果事务已完成，仍交付原回执。开发流关闭后忽略晚到的输出和工具请求。已发往供应商的请求可能继续执行或计费。

**排查提示。** 断开浏览器并不等同于后端已经确认取消。要停止任务，请使用停止按钮。刷新后若发现仍有活动生成任务，可以在同一账号的其他标签页发起停止。

[VersionService.java · L33-37](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionService.java#L33-L37) · [VersionService.java · L79-86](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionService.java#L79-L86) · [VersionGeneration.java · L74-93](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionGeneration.java#L74-L93) · [VersionIntegrationTest.java · L889-909](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L889-L909)

<a id="events"></a>

## 17　进度、回执和断线恢复

SSE 在一条连接里传送文字、阶段进度、保存结果和错误。前端把实时展示和最终确认分开处理，避免模型刚输出「完成」就提前刷新预览。

| SSE 事件 | 数据 | 界面动作 |
| --- | --- | --- |
| `generation-progress` | `report` 的完整当前快照 | 更新步骤、轮次和停止按钮 |
| 默认 `message` | `d` 字符串 | 累加到本轮回复 |
| `version-saved` | `versionId`、`versionNo`、`operationId` | 确认保存，记录版本序号 |
| `business-error` | `code`、`message`、`error` | 展示原因，保留原工作版 |
| `done` | 空数据 | 结束读取，核对是否已有保存回执 |

```mermaid
flowchart LR
    A["结束或断线"] -->|已有回执| C["刷新版本与预览"]
    A -->|缺少回执| D["按请求号查操作"]
    D -->|确认成功| C
    D -->|未确认| F["提示核对任务"]
    classDef ok fill:#ecfdf5,stroke:#13805a,color:#12593f
    class C ok
```

*图 9　断线后的处理路径。另一个标签页更新了工作版本，也不能证明本次请求已经成功。*

### 重新开发时如何处理半截回复

```ts
if (report.attempt > round) {
  round = report.attempt
  output = ''
  handlers.output('')
}
```

[useGenerationStream.ts · L86-90](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/composables/useGenerationStream.ts#L86-L90)

迟到的旧轮次进度会被忽略。进入新轮次时清空上一轮文字，保留时间线的退回原因。接收方不会把两个完整 HTML 文档拼成一个答案。无效消息、网络中断和缺失回执都会引导工作台核对结果，避免盲目重发生成请求。

[AppController.java · L81-109](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/controller/AppController.java#L81-L109) · [useGenerationStream.ts · L127-129](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/composables/useGenerationStream.ts#L127-L129) · [AppChatPage.vue · L935-948](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/pages/app/AppChatPage.vue#L935-L948)

<a id="frontend"></a>

## 18　从首页到工作台，怎样保持操作连续

首页负责创建应用，工作台负责第一次生成和后续修改。两处共用同一个模式选择器，用户不需要在跳转后重新选择。首轮已有任务时，工作台会展示活动状态，避免重复提交。

<p align="center" class="mobile-shots">
  <img src="screenshots/agent-home-mobile.png" width="36%" alt="手机上输入需求并选择双 Agent">
  <img src="screenshots/agent-workspace-mobile.png" width="36%" alt="手机上的对话、版本回执和运行报告入口">
</p>

*图 10　手机上的创作台与对话页。输入区保留模式入口，对话与预览分开显示。*

### 按页面状态找组件

- **准备发送。** `GenerationModePicker` 在首页与对话页同步选项名称和费用提示。`selectedMode` 用账号、应用 ID 组成存储键。
- **等待输出。** `GenerationActivity` 读取当前步骤、已通过的检查和最近一次退回原因。当前阶段用 `role="status"` 标记。修复时保留上一版可交互的预览。
- **终止或失败。** 停止请求发出时禁用重复点击，进入封存阶段后收起停止入口。出错后保留原因和原预览。输入框为空时恢复本次草稿，最多 1,000 个字符。
- **保存成功。** `VersionReply` 把版本入口、运行报告和代码展开分开。点击报告直接定位对应的版本，避免误读当前工作版本的审查记录。

[GenerationActivity.vue · L23-39](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/components/version/GenerationActivity.vue#L23-L39) · [VersionReply.vue · L42-65](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/components/version/VersionReply.vue#L42-L65) · [AppChatPage.vue · L895-900](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/pages/app/AppChatPage.vue#L895-L900)

<a id="report"></a>

## 19　读懂一份运行报告

从 V2 回复下方点击「运行报告」，或在历史版本里选择 V2，再打开同名页签。先看概览里的修复和审查次数，再把执行过程、审查记录与代码差异对应起来。

![V2 的运行报告，含执行过程、两轮审查结论和源码变更统计](screenshots/agent-report.png)

*图 11　这是同一次生成的八个步骤。初审要求修复，复审通过，最后只有一份 V2。*

| 步骤 | 从报告里能读出的事实 |
| --- | --- |
| 准备 → 开发 → 检查 | 从 V1 出发，第一轮产物的入口和引用通过检查 |
| 初审 → 修复 | 初审发现按钮缺少事件，第二轮拿到明确反馈 |
| 重新检查 → 复审 | 修复后的候选再次通过程序检查，第二次审查通过 |
| 封存 | 正式快照已校验。上一版已载入时，点击「对比 V1」核对修改 |

报告显示「跳过」或「截取」时，要结合变更文件确认关键路径是否被审查覆盖。报告无法证明所有交互都可用。发布前仍要手动检查关键操作、移动端和空状态。

### 为什么有的版本没有报告

旧记录、导入的基线、恢复产生的版本都有单独的空状态说明。加载失败时可点「重新加载」。快速切换版本时组件会让旧请求失效，避免把 V1 的报告显示在 V2 名下。失败的生成没有新版本，可以从对话中的失败提示查原因。

[VersionWorkspace.vue · L254-261](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/components/version/VersionWorkspace.vue#L254-L261) · [VersionReport.vue · L33-64](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/components/version/VersionReport.vue#L33-L64) · [VersionReport.vue · L155-186](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/components/version/VersionReport.vue#L155-L186)

<a id="usage"></a>

## 20　耗时、文件数与 Token 如何计算

这些指标解释一次生成的执行过程。估算实际费用还要看服务商的计费规则。

### 执行耗时

从编排开始计时，到快照校验结束。总耗时包含阶段切换，不包含最后的事务提交、网络回传和前端刷新。各阶段分别取整到毫秒，相加会有差异。

### 文件变更

统计对象是最终候选的源码清单和开始时的工作版源码清单。文件路径相同但大小或哈希不同，计一次修改。首次生成时基准为空，所有源码均为新增。

```java
int added = 0, modified = 0;
for (var file : after.entrySet()) {
    var old = before.get(file.getKey());
    if (old == null) added++;
    else if (!old.equals(file.getValue())) modified++;
}
changes = new Changes(added, modified, before.size() + added - after.size());
```

[GenerationTrace.java · L54-60](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/GenerationTrace.java#L54-L60)

例如，原有 5 个文件，新增 2 个、修改 1 个，最后有 6 个文件。删除数为 `5 + 2 − 6 = 1`，共变更 4 个。文件改名通常算一次新增和一次删除。被退回的候选、依赖目录、编译产物不会额外计入。

### 模型请求和用量

```java
public synchronized Usage finishRound() {
    var result = new Usage(calls, calls > 0 && reported == calls ? tokens : null);
    calls = reported = tokens = 0;
    return result;
}
```

[DevelopmentStream.java · L66-70](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/ai/DevelopmentStream.java#L66-L70)

开发端每次调用流式模型时计数，工具调用产生的续写也算。只有本轮每次响应都提供有效总量，才显示本轮 Token 数。审查端按每次成功解析的审查响应单独记录。

| 测试输入 | 请求次数 | 展示结果 |
| --- | --- | --- |
| 第一次 10 入、4 出，第二次 12 入、5 出 | 2 | 31 tokens |
| 第一次 20 入、6 出，第二次没有用量 | 2 | 隐藏该轮 Token 数 |
| 刚结束一轮，再次读取且没有新请求 | 0 | 没有上轮残留 |

服务商内部重试以及取消后仍在计费的部分以账单为准。

[DevelopmentStreamTest.java · L27-42](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/ai/DevelopmentStreamTest.java#L27-L42) · [GenerationTrace.java · L63-69](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/GenerationTrace.java#L63-L69)

<a id="api"></a>

## 21　接口速查与错误处理

以下路径相对于 `/api`，请求需携带登录会话。只有应用所有者可以查看记录、查询报告或停止操作，不能跨应用访问。

| 方法与路径 | 参数放置与返回值 |
| --- | --- |
| `GET /app/chat/gen/code` | 查询参数。返回 SSE，事件见第 17 节 |
| `GET /app/version/list` | 传 `appId`，返回工作版、线上版、活动操作和分页历史 |
| `GET /app/version/operation` | 传 `appId`、`requestId`，返回操作状态和结果版本 |
| `POST /app/version/cancel` | JSON 请求体，含 `appId`、`requestId`。返回操作最终状态 |
| `GET /app/version/report` | 传 `appId`、`versionId`，返回报告或空值 |

### 如何发起双 Agent 生成

```vue
{
  appId: app,
  message: prompt,
  requestId: id,
  mode: generationMode.value,
  expectedCurrentVersionId: head.value?.id ?? '0',
},
```

[AppChatPage.vue · L903-909](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-frontend/src/pages/app/AppChatPage.vue#L903-L909)

`appId` 与 `message` 必填。后端接受 1 至 4,000 个字符的非空需求。模式省略或为空时使用 `FAST`，可选 `SMART` 或 `TEAM`，其他非空值报参数错误。建议每次都带上请求号和预期版本。

普通接口先读 `code`，成功时再读 `data`。长整型主键请保留字符串，避免丢失精度。`versionNo` 仅用于展示序号。

### 常见业务码

| 代码 | 处理建议 |
| --- | --- |
| `40901` / `40902` | 工作版本已变或有任务进行中，刷新并核对 |
| `40903` | 请求号已用于不同参数，先查原操作 |
| `40904` / `40905` | 快照不完整或超过文件限制，核对存储和工程规模 |
| `40906` | 已停止，原工作版本不变 |
| `50001` | 根据阶段提示排查模型、工程或存储故障 |

当前生成接口沿用 GET。不要在需求中写密钥或个人敏感信息，部署时关闭代理和访问日志中的查询串记录。

[AppVersionController.java · L64-74](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/controller/AppVersionController.java#L64-L74) · [AppController.java · L67-78](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/controller/AppController.java#L67-L78) · [ErrorCode.java · L15-20](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/exception/ErrorCode.java#L15-L20)

<a id="setup"></a>

## 22　启动、升级和模型选择

功能接入 `CodeGenesis-backend` 的单体应用和 `CodeGenesis-frontend` 的独立前端。准备 JDK 21、Maven 3.9、Node.js 22.12 或更新版本、MySQL 8 与 Redis。单体服务执行 Vue 构建时也要能在自己的环境里找到 npm。

### 确定数据库状态

| 当前状态 | 操作 |
| --- | --- |
| 新项目 | 使用 [create_table.sql](../CodeGenesis-backend/sql/create_table.sql) 初始化数据库 |
| 旧项目还没有历史版本 | 备份后按[升级步骤](versions.md#升级已有实例)执行一次增量脚本 |
| 已启用版本管理 | 复用现有表和操作状态，无新增 DDL，无需重跑脚本 |

`CODEGENESIS_VERSION_ROOT` 默认为单体工作目录下的 `.version-store`。升级时沿用原持久化路径，并为 `reports` 子目录保留写权限。切换后端工作目录可能让程序找不到旧快照。请把版本目录和数据库一起备份。

### 配置与启动

根据[项目 README](../README.md#本地启动)设置数据库、账号密码盐和 Redis。新环境可选服务端默认模型，也可登录后配置个人模型。已有用户部署需保留原密码盐与个人模型主密钥。不要把服务端凭据写进前端构建变量。

```powershell
# 终端一，从仓库根目录启动单体
Set-Location CodeGenesis-backend
mvn spring-boot:run

# 终端二，也从仓库根目录开始
Set-Location CodeGenesis-frontend
npm ci
npm run dev
```

使用浏览器访问 `http://localhost:5173/`，登录后创建一个简短的 HTML 清单页，先用快速模式确认基本生成和预览，再用双 Agent 修改交互。打开对应版本的报告，核对是否有独立审查记录。

**选择模型时要验证三件事。** 开发端需要流式输出，Vue 还需要工具调用，审查端要能用普通对话稳定返回指定格式的 JSON。设置页的连接测试只验证基本对话。更多细节见[个人模型设置](model-settings.md)。

<a id="verify"></a>

## 23　复现构建与回归测试

本轮使用隔离的 MySQL、Redis 和临时版本目录，模型响应来自自动化测试。执行前新建以 `cg_version_test_` 开头的专用库。复制建表脚本，将开头建库和选库语句都改为测试库名后再初始化，避免误连已有环境。

### 准备测试终端

- 在当前进程设置 `MYSQL_URL`、`MYSQL_USERNAME`、`MYSQL_PASSWORD`，并使用独立的 `CODEGENESIS_PASSWORD_SALT`。
- 指向隔离的 Redis，设置独立的 `SPRING_SESSION_REDIS_NAMESPACE`。测试会创建、修改和清理临时账号与应用记录。
- 确认 Java 21、Node.js、npm、Chrome 和匹配的 ChromeDriver 可用。Vue 测试需要能安装依赖或已有完整缓存。

```powershell
# 仓库根目录，先构建正式前端，再为测试服务器生成 /api/ 产物
Set-Location CodeGenesis-frontend
npm ci
npm run build
npm run pure-build -- --base=/api/ `
  --outDir ../CodeGenesis-backend/target/version-ui --emptyOutDir

Set-Location ../CodeGenesis-backend
$env:CODEGENESIS_VERSION_IT = "true"
$env:CODEGENESIS_VERSION_UI = "true"
$tests = @(
  'CodeParserTest','PlatformBugfixRegressionTest','SnapshotStoreTest',
  'VersionModelTest','VersionIntegrationTest','PersonalModelTest',
  'ModelSettingsControllerTest','ModelSettingsServiceTest',
  'AiModelAccessTest','DashScopeClientTest','WebScreenshotUtilsTest',
  'CodeGenesisApplicationTests','DevelopmentStreamTest','CodeReviewerTest',
  'VueProjectBuilderTest'
) -join ','
mvn "-Dtest=$tests" package
```

先检查 Maven 的失败、错误和跳过计数，再看 `target/surefire-reports`。浏览器截图输出到 `target/visual-checks`。Vue 用例故意让第一次编译失败，最终断言修复后能构建且恢复时无需再构建。

只跑单元测试时，可在后端目录使用 `mvn "-Dtest=DevelopmentStreamTest,CodeReviewerTest,VueProjectBuilderTest" test`。它不能代替包含数据库和浏览器的整轮验收。

[VersionIntegrationTest.java · L60-75](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L60-L75) · [VersionIntegrationTest.java · L112-119](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L112-L119)

<a id="proof"></a>

## 24　哪些结论已有自动化证据

功能提交 [`277b1d5`](https://github.com/jcp05204-sudo/CodeGenesis/commit/277b1d53ef9bee18ea1e25b0973add29ba2f499c) 通过前端类型检查、Vite 生产构建和本次改动文件的 ESLint 检查。后端选定 15 个测试类进行打包验证，两轮各运行 63 项，失败、错误和跳过均为 0。以下按最后一轮统计。

| 检查组 | 用例数 | 覆盖内容 |
| --- | ---: | --- |
| 版本集成 | 21 | HTTP、SSE、真实数据库、浏览器、构建与恢复 |
| 快照、版本模型、审查、开发流和构建器 | 12 | 内容校验、材料范围、协议、用量和构建错误分类 |
| 个人模型、模型访问、客户端和设置 | 22 | 账号隔离、配置选择、凭据保护和请求格式 |
| 解析、已有缺陷回归、应用启动和截图 | 8 | 基础能力与既有行为 |

### 关键证据从哪里找

**模型请求是否真的发出。** 一个本地 HTTP 服务按顺序返回初稿、退回、修复稿、通过。测试使用兼容客户端发出四次请求，检查审查端两次收到的候选内容不同，修复端收到了旧稿和反馈，最终有效对话只有原需求和修复稿。

[VersionIntegrationTest.java · L632-693](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L632-L693)

**中间结果会不会进入历史。** 另一个用例依次触发入口截断、审查退回、最终通过。三次开发、两次审查只产生一次保存回执。重放请求仍返回原版本，切换模式复用原请求号被拒绝。原线上版本保持不变。

[VersionIntegrationTest.java · L699-748](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L699-L748) · [VersionIntegrationTest.java · L815-831](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L815-L831)

**用户是否能操作。** 真实 Chrome 点击筛选和恢复，验证可见条目从 4 变 1 再回到 4。还检查了报告切换、代码差异、停止、刷新和跨标签页操作。不同用例覆盖 320、390、768、1024、1100、1280 和 1440 像素宽度。

[VersionBrowser.java · L127-224](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionBrowser.java#L127-L224) · [VersionIntegrationTest.java · L834-851](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L834-L851)

**证据的边界。** 测试验证了编排、调用协议和页面行为。模型响应可控，未调用真实付费模型，外部截图上传也使用替身。这些结果无法预测模型在开放需求上的审查准确率或实际账单。

<a id="diagnostics"></a>

## 25　从一次请求定位问题

先从浏览器网络面板记录 `appId`、`requestId` 和最后一个阶段。优先调用操作查询接口。请勿直接转发包含需求、会话、密钥或临时预览授权的完整网络记录。

### 如果有数据库只读权限

下面的查询使用两个绑定参数，依次传入应用主键和请求号。只查询必要状态，无需读取聊天正文或模型凭据。

```sql
SELECT o.kind, o.state, o.errorCode, o.leaseUntil,
       o.resultVersionId, v.versionNo,
       a.currentVersionId, a.deployedVersionId
FROM app_version_operation o
JOIN app a ON a.id = o.appId
LEFT JOIN app_version v ON v.id = o.resultVersionId
                       AND v.appId = o.appId
WHERE o.appId = ? AND o.requestId = ?;
```

| 现象 | 先查什么 | 下一步 |
| --- | --- | --- |
| 已结束却没看到新版 | 原请求是否为 `SUCCEEDED` | 按结果版本号找记录，刷新预览。其他标签页可能已生成更新版本 |
| 一直提示忙 | 活动请求号、状态和租约 | 对本人正在进行的生成点停止。异常退出后等过期回收，避免手动清指针 |
| 每次都在审查结束时报错 | 审查服务是否可用，是否能按协议返回 JSON | 核对模型配置和限额。修复配置后用新请求重试 |
| 检查通过却没有提交 | 最后阶段、磁盘空间、`reports` 写权限 | 恢复目录权限并核对工作版本。报告写入失败会阻止提交 |
| 有版本但没有报告 | 版本类型和是否早于本次升级 | 导入和恢复没有新报告。恢复版应查原版本。新生成版本检查备份完整性 |
| Vue 出现编译错误 | 构建诊断和失败轮次 | 区分源码缺陷、缺包与网络或权限问题 |

工作版和线上版可以对应不同主键。若线上看起来仍是旧样式，先比较两个指针，再确认是否已明确部署。不要通过直接改表或替换历史快照来修复显示问题。

[create_table.sql · L72-109](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/sql/create_table.sql#L72-L109) · [VersionLedger.java · L108-116](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/main/java/com/codegenesis/platform/version/VersionLedger.java#L108-L116)

<a id="demo"></a>

## 26　用两段演示讲清楚改进

第一段用「仅看待办」演示从提出需求到完成验收。第二段使用另一组已发布版本演示恢复。两组场景分别独立运行，图中的版本号属于各自应用。

### 第一段　修改交互，只保存通过的结果

1. 从 V1 打开双 Agent，要求新增「仅看待办」并可恢复全部。指出用户只发出了一次请求。
2. 打开 V2 的报告，找到初审意见，再看复审。切到代码差异，找到新增的点击处理逻辑。
3. 在应用中点击两次，检查清单条目数。解释程序检查、源码审查、浏览器操作分别给出了什么证据。

真实模型也可能首轮就通过。若需要稳定演示一次退回，请运行第 23 节的 `agentWorkspaceInChrome` 用例，或使用本文图 2 和图 11。

### 第二段　恢复内容，保留历史与线上版本

![历史版本页面对比，V5 是当前工作版，选中 V2，线上为 V4](screenshots/agent-versions.png)

*图 12　恢复操作前，先确认当前工作版本、所选内容和线上版本各自指向哪里。*

先对比页面，再看代码差异。确认恢复到 V2 后，工作版变成 V6，线上仍为 V4。选择 V6 查看报告，会看到恢复来源。接下来可以直接撤销恢复得到 V7，也可以从 V6 继续生成内容。两种操作会产生不同的 V7，演示时任选一条路径。

**可以这样总结。** 开发 Agent 写出可运行的候选，审查 Agent 帮助找遗漏。平台负责限制尝试次数和控制保存，用户仍然决定要不要发布。

[VersionIntegrationTest.java · L401-442](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L401-L442) · [VersionIntegrationTest.java · L448-507](https://github.com/jcp05204-sudo/CodeGenesis/blob/277b1d53ef9bee18ea1e25b0973add29ba2f499c/CodeGenesis-backend/src/test/java/com/codegenesis/platform/version/VersionIntegrationTest.java#L448-L507)

<a id="scope"></a>

## 27　部署前还要检查什么

这次改进解决了从生成候选到保存工作版本的控制问题。用于对外服务前，需要结合运行环境、数据类型和预算再做评估。

### 四项上线检查

| 项目 | 已有约束 | 部署时仍需落实 |
| --- | --- | --- |
| Vue 构建 | 单独构建目录，旧产物清理，命令超时 | 在受限执行环境隔离脚本、宿主机凭据、网络和资源。当前实现仍调用主机 npm |
| 模型与隐私 | 按用户选择模型，限制工具和审查材料，遮盖常见凭据 | 检查服务商数据授权、日志策略和真实样本。模型可能受源码中的误导性文本影响 |
| 成本与性能 | 模式显式选择，至多两次自动修复，分步记录用量 | 配置供应商限额，监控等待时间和用量。轮次上限无法直接换算为费用上限 |
| 多实例与备份 | 数据库租约和操作锁，按应用区分存储路径 | 使用一致的私有持久化存储。历史预览授权仍在进程内，需会话黏性或共享机制 |

优先在隔离环境用脱敏项目试跑。分别选一个 HTML 小改动、一个多文件引用错误和一个 Vue 编译错误。记录每个模式首次通过率、最终通过率、每次成功生成所需的请求次数和时长，再决定哪些任务适合默认启用审查。当前默认仍是快速生成。

### 版本承诺与边界

- 成功生成只产生一个新生成版本。尚未接入版本管理的旧工程可能先建立一条独立的导入基线。
- 失败和停止不会把候选升级为新的工作版，但可能保留用户消息、失败提示或待清理文件。发布始终是另一个操作。
- 审查读取有限的源码证据。浏览器回归属于项目测试，生产生成过程没有为每个候选自动启动浏览器。
- 本文对应独立前端和单体后端。微服务示例及独立工作流未接入这套版本记录和协作流程。

[返回阅读指南](#guide) · [查看功能提交](https://github.com/jcp05204-sudo/CodeGenesis/commit/277b1d53ef9bee18ea1e25b0973add29ba2f499c) · [历史版本文档](versions.md) · [个人模型文档](model-settings.md)
