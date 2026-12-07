# 质衡插件扩展模型笔记（研究用）

> 整理自平台插件设计讨论：执行通道、hostVersion、出站集成、JAR 热装与开口子策略。  
> **契约以 [platform-plugins.md](./platform-plugins.md) 为准**；本文只作思路备忘，不替代说明书字段与启用算法。  
> **口子总表见 §2**（含已有 / 部分落地 / 拟增）。

---

## 1. 插件在解决什么

质衡插件不是「一切扩展的万能袋」，而是两面：

| 面 | 典型事 | 现在怎么落 |
| --- | --- | --- |
| 被测面 | 存档、造数、拨钟、混沌、分机代跑 | 被测旁（或分机）短命 CLI |
| 质衡贡献面 | 徽章、面板、调色板节点、AI tools、挂点 | 说明书 `ui` / `hooks` / `ai` + 平台调度 Invoke |

判定口诀（与契约一致）：须被测配合的执行 → 插件；强绑引擎且全局都要 → 核心；界面随装卸出现 → 插件 UI 贡献。

刻意不做：公网 JAR 热装进质衡 JVM、开放全局能力名录、插件间 `requires`、改质衡自身时钟/库。

---

## 2. 平台口子总表

说明：

- 只列**平台侧口子**（宿主何时回调、贡献挂哪、给什么上下文）。各插件私有 `capabilities` 名（如 `archive.create`）**不是**平台口子，不列入。
- **状态**：`已有` = 契约已写；`部分落地` = 契约有、实现未齐；`拟增` = 研究备忘，未进契约，落地时可能升 `hostVersion`。
- 拟增项可增可减，以日后写入 [platform-plugins.md](./platform-plugins.md) 为准。

### 2.1 跑流挂点（hooks）

平台在固定生命周期调用；说明书 `hooks[].name` + `invoke[]`（须为本包能力）。

**要统一。** 不宜按引擎微事件一人一枚枚举（每挂一次往往起进程，枚举膨胀 = 调度与兼容面一起炸）。收成两层：

#### 2.1.1 控制类（可改被测 / 默认可 `fail_run`）——保持现有五枚举

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `onRunPrepare` | 已有 | 跑前 |
| `onRunFinalize` | 已有 | **无论成败**都走；Context 带 `runOutcome`（success / failed / aborted） |
| `onCheckpoint` | 已有 | 快照 |
| `onFlowInspect` | 已有 | 流检查；与 `ui.inspections` 配合 |
| `onAwaitInput` | 已有 | 等人输入 |

用 Finalize 吃掉拟增里的 `onRunFailed`、`onNotify`：通知 / 出站 Host worker 挂 Finalize（看 `runOutcome`），不必再开终态专用枚举。

#### 2.1.2 观察类（拟增，默认只读、失败宜 skip）——最多再加两枚

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `onStep` | 拟增 | 单步边界；Context 带 `phase: start\|end`、节点信息、可选 `assertionFailed` / `retried` |
| `onHttpExchange` | 拟增 | HTTP 完成后只读观察（脱敏/录制）；**不**给改写请求权 |

不再单列：`onStepStart` / `onStepEnd`（并入 `onStep.phase`）、`onAssertionFailed` / `onRetry` / `onBranch`（变 Context 标志或留给审计/Webhook 消费者）、`onRunFailed` / `onNotify`（并入 Finalize）。

#### 2.1.3 统一原则（备忘）

1. **枚举少、Context 富**：生命周期阶段用挂点名；成败、重试、分支用字段。  
2. **控制 vs 观察分开**：观察类默认不 `fail_run`，避免录制插件拖垮整跑。  
3. **跑后集成优先 Finalize + placement=host**，或平台 Webhook；不要为企微/邮件各开挂点。  
4. 真要改引擎语义（同步改写请求体等）→ 主仓能力，不是再堆 hook 名。

### 2.2 唯一运行入口与通道

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `Invoker.invoke(pluginId, capability, args, …)` | 已有 | 唯一执行入口；必须带 pluginId |
| 通道 `local-exec` | 已有 | 质衡本机起子进程 |
| 通道 `exec-agent` | 已有 | 环境启用 `providesExecChannel` + `baseUrl` 时 HTTP 代跑 |
| `runtime.cli`（bin / pingArgs / argMap） | 已有 | 被测旁或本机 CLI 规格 |
| `runtime.placement: host \| sut` | 拟增 | 质衡侧 vs 被测侧；出站集成用 host，禁止误推 SUT |
| `runtime.hostCli` / Host worker | 拟增 | 与 placement=host 配套的质衡侧短命进程约定 |

### 2.3 总闸与兼容闸

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `capabilities[].gate: destructive` | 已有 | 与环境 `allowDestructiveReset` 联动 |
| `hostVersion` `{min,max?}` | 已有 | 装包/启用/Invoke；列表 `hostCompatible` |
| `gate: network` / `exfil` 等 | 拟增 | 更细总闸（出站外发等） |
| 挂点失败策略（skip / continue） | 拟增 | 现默认 fail_run |

### 2.4 界面与画布贡献（ui / uiSlots）

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `uiSlots[]` 裸槽互斥 | 已有 | 如 `flow.badge.*`、`flow.banner.*` |
| `ui.chrome`（徽章/横幅等） | 已有 | 官方包至少一种可见贡献 |
| `ui.env`（环境页、panel.entry） | 已有 | 壳渲染 configSchema；可选远程 ESM 面板 |
| `ui.palette.nodes` → 引擎 `pluginAction` | 已有 | 不新增 FlowNodeType |
| `ui.inspections` | 已有 | 可选；invoke 类走 onFlowInspect |
| banner 自动补 `flow.banner.{id}` 槽 | 已有 | 未手写 uiSlots 时平台补 |
| `ui.report.sections` | 拟增 | 跑完报告页插入段落 |
| `env.tab.*` 槽 | 拟增 | 环境多页签贡献 |
| `project.settings.*` 槽 | 拟增 | 项目设置区贡献 |
| 画布节点角标 / 边提示 | 拟增 | 只读装饰，不改引擎语义 |
| 跑流时间线 / 审计步展示贡献 | 拟增 | 自定义审计行呈现 |
| 模板「插件不可用」占位加强 | 拟增 | 前端缺口 |

### 2.5 AI / 助手

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `ai.tools[]` | 已有 | 造流助手 / MCP；经 Invoker，约定不直接改图 |
| Tool 分级（只读查询 vs 会 Invoke） | 拟增 | 分闸与授权展示 |
| `onFlowAssist` | 拟增 | 造流前后补上下文（仍走 Staging 确认再改图） |

### 2.6 配置、挂载与上下文

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `configSchema` | 已有 | 环境配置 JSON Schema |
| `projectMount` + `inject` | 已有 | 项目挂载；禁止 inheritFrom |
| `argsSchema` | 已有 | 节点/工具参数 |
| Host/Context 白名单（推送） | 部分落地 | Invoke 时平台塞入：envId、runId、projectId、pluginId、capability、args、envConfig、projectMount、受控 audit；边界测试已有，完整对象键仍收紧 |
| Secret 槽声明 | 拟增 | 平台注入密钥，禁止进流程图 |
| `configSchema` 版本与迁移提示 | 拟增 | 大改配置时的升级路径 |

### 2.7 数据面：查询 / 修改

分清**被测数据**与**质衡平台数据**。前者不是平台口子（走本包 capability + CLI）；后者才谈 Host 读/写口子。当前几乎只有「Invoke 时推一把 Context」，**没有**插件主动查库、也**没有**写平台业务表的口子——这是有意收紧，但表上要显式列清。

#### 2.7.1 被测侧数据（SUT）

| 口子 / 模式 | 状态 | 说明 |
| --- | --- | --- |
| 私有 capability + CLI（查/改被测库、Redis 等） | 已有（模式） | 如存档、造数；平台只负责 `Invoker` 调度，**不**定义 `sut.query` 全局口子 |
| 总闸 `destructive` | 已有 | 破坏性改数能力与环境闸联动 |
| 被测旁「通用 SQL 查询」平台口 | **不做** | 保持各插件自管；避免平台变成被测 ORM |

#### 2.7.2 质衡侧 · 查询（只读）

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| Invoke Context 推送（见 §2.6） | 部分落地 | 被动拿到当次调用相关字段，不是通用查询 |
| 只读投影 `host.read.runSummary` | 拟增 | 当次/指定 run 摘要、步骤结果概览 |
| 只读投影 `host.read.failures` | 拟增 | 失败断言 / 失败步骤列表 |
| 只读投影 `host.read.flowMeta` | 拟增 | 流 id/名/版本等元数据（不含草稿全文也可分期） |
| 只读投影 `host.read.envBindings` | 拟增 | 本插件相关启用与 config 投影 |
| 只读投影 `host.read.auditSlice` | 拟增 | 本 pluginId 近期审计片段 |
| AI / MCP 只读 tool 经投影 | 拟增 | 与 §2.5 分级对齐；仍白名单资源 |

约定：投影 = **命名资源 + 过滤参数**，不是开放 SQL / 任意 REST。声明进说明书或 Host API 表后，升 `hostVersion`。

#### 2.7.3 质衡侧 · 修改（写入）

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| 受控审计写入（Invoke 路径） | 部分落地 | 跑流/调用日志；运营 UI 可加强 |
| 附件 / 证据回写到 run | 拟增 | CLI 产物挂到当次 run，供报告/导出 |
| Staging 提案（改图/改用例意图） | 拟增 | 插件或 AI **不直写**画布；只交提案 → 人确认 → 平台保存（与现有 AI 助手路径同哲学） |
| 写环境 config / 本包 mount（经平台 API） | 拟增 | 可选；须鉴权 + 仅本 pluginId 作用域 |
| 直写用例 / 流定义 / 项目成员等 | **不做** | 属产品核心写路径，不开放给外包进程 |
| 插件任意调质衡写接口 | **不做** | 同 §2.9 |

### 2.8 结果、导出与集成事件

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| 写审计（Invoke 路径） | 部分落地 | 见 §2.7.3；运营可查 UI 可加强 |
| `export.providers` / `onExport` | 拟增 | 自定义导出（JUnit/客户模板等） |
| 失败证据包钩子 | 拟增 | 打包 CLI 产物/附件（可与附件回写衔接） |
| 平台 Webhook 事件名录 | 拟增 | 跑完/失败等推给外部系统（口子在事件，不必须 CLI） |
| 出站集成挂点（与 Host placement 配套） | 拟增 | 企微/邮件/Jira 等 |

### 2.9 治理与运维向（偏平台能力，不全是说明书字段）

| 口子 / 能力 | 状态 | 说明 |
| --- | --- | --- |
| 启用集 / 停用摘 UI | 已有 | 图上 pluginAction 即时失效 |
| zip / 发现目录装包 | 已有 | 登记说明书 |
| 卸包与贡献清理 | 已有 | 清图上插件步骤 / 条件清 snapshotBefore + 软删挂载与绑定 + 勾选环境卸被测 CLI + 删插件目录中的包（唯一目录，重启不复活） |
| SHA256 / 签名强制校验 | 拟增 | 第三方包信任 |
| 配额/并发声明 | 拟增 | 环境限流前策略 |
| 插件开发调试面 | 拟增 | 宿主侧跟踪 Invoke |

### 2.10 明确不当作口子开放的

| 项 | 说明 |
| --- | --- |
| 业务能力名全局名录 | 能力私有于 pluginId |
| JAR 热装 / 内部类 / Spring Bean | 禁止第三方 |
| 每插件一种 FlowNodeType | 统一 pluginAction |
| 插件间 requires / inheritFrom | 禁止 |
| 插件反向任意质衡 API / 任意 SQL | 仅白名单 Context + 命名投影 |
| 直写画布、用例、权限与核心业务表 | 改图走 Staging；其余走产品 API |
| 平台级「通用被测查数/改数」口子 | 被测数据由各插件 CLI 自管 |

### 2.11 建议落地顺序（拟增）

1. `runtime.placement`（host/sut）+ 出站/通知挂 Finalize（Finalize + `runOutcome` 已落地）  
2. `ui.report.sections` / 导出贡献  
3. **数据面只读投影**（先 `runSummary` / `failures`，再 flowMeta / auditSlice）  
4. 附件回写、Secret 槽、更细 gate、Webhook；Staging 提案若 AI/插件要改图再开  
5. 观察类：`onStep` / `onHttpExchange`（默认 skip，Context 富）  

---

## 3. 沟通方式：三种模型

### 3.1 同进程 JAR（IDEA / Jenkins 一类）

- 插件类加载进宿主 JVM，实现扩展点接口。
- 沟通 = **方法调用**（可传宿主对象）。
- 仍然必须靠**公开口子**；乱碰内部类无兼容承诺。

### 3.2 HTTP / 常驻代理（质衡的 exec-agent）

- 质衡把「跑哪个 bin、参数、config」POST 给被测旁代理；代理再起进程。
- 沟通 = **网络请求**。
- 用于质衡与被测**不在同一台机**。

### 3.3 子进程 local-exec（质衡默认）

- 质衡用 `ProcessBuilder` 在**质衡进程所在机器**起子进程。
- 沟通介质：
  - 命令行参数
  - 临时 JSON + `--config` 路径
  - 子进程 stdout / stderr
  - exit code
- **不是** HTTP，也**不是**把插件嵌进 JVM。
- 「本机」相对质衡 JVM；CLI 须在质衡机能执行到的路径（`cliBinDir` / PATH）。同机靶场常用；分机要用 exec-agent。

---

## 4. 通道怎么选：local-exec vs exec-agent

环境级推断（不是每个业务插件自己选）：

1. 环境是否启用了说明书 `providesExecChannel=true`、且 hostVersion 兼容的插件（官方为执行代理）？
2. 其环境 config 是否有非空 `baseUrl`？
3. 是 → 整次 Invoke 走 **exec-agent**；否则 → **local-exec**。

说明书里没有「本包强制某种通道」字段。

---

## 5. hostVersion 与旧包

- 说明书对象：`{ "min": n }` 或 `{ "min": n, "max": m }`；官方默认无上界 `{ "min": 1 }`。
- 宿主公布正整数代际 `CURRENT`（不是产品 semver）。
- 装包 / 发现 / 启用：不兼容 → `HOST_VERSION_MISMATCH`。
- 已启用但不兼容：**不**自动改 `enabled`；Invoke 硬失败；挂点收集与通道推断跳过；环境列表 `hostCompatible=false` 提示。
- 未安装的本地 zip：装的时候再验，不追磁盘闲置包。
- 产品升级 ≠ 自动停用插件；兼容边界靠插件声明 + 运行期再验。

三线分离：`pluginVersion`（包 semver）≠ `hostVersion`（契约代际）≠ 产品 `qualitest.version`。

---

## 6. 出站集成（Jira / 企微等）怎么想

- **不要**往被测装 CLI，**不要**走 exec-agent 推到靶场。
- 推荐：说明书 + **质衡侧**短命 worker；Invoke 仍可用 local-exec（起质衡机器上的二进制）。
- 质衡 ↔ 插件：仍可是子进程（参数 / config / stdout）。
- 插件 ↔ 外部系统：通常是 HTTP（调 Jira API 等）。
- 「没有被测 CLI」≠「不能有命令行程序」；差在**部署面 = 质衡**，不是被测。
- 契约上可后置：`runtime.placement: host | sut`，避免误推被测、误走 exec-agent。
- 语言：官方可继续 Go 单文件；不强制。不必为此上 JAR。

---

## 7. JAR 热装：用处、错觉、要不要

### 业务上真能放大的

深嵌宿主：引擎热路径、鉴权 Filter、换存储 SPI、OEM 包装、同步改内存领域对象。  
放大的是「**改写质衡自己的深度**」，不是存档/拨钟/出站这类事。

### 常见开源（同进程加载 JAR；免重启另说）

Jenkins、SonarQube、Elasticsearch（装完常要重启节点）、IntelliJ、Eclipse/OSGi、Kafka Connect 等。

### 对质衡

当前主线（第三方默认不可信 + 被测面 + CLI）→ **继续禁止 JAR 进质衡进程**合理。  
缺能力时优先：**加扩展点 / Host 侧 placement**，不是先上热装。

### 「不开口子、让插件自己翻内部类」为什么不成立

- 短期像万能，长期绑死私有实现，一重构生态全炸。
- 第三方权限 = 质衡本人。
- IDEA/Jenkins **同进程也大量开口子**；同 JVM ≠ 随便改内核。
- 放开内脏会把内部类逼成未声明的公共 API，比好好设计口子更贵。

---

## 8. 和 IDEA 开口子对比

| | IntelliJ | 质衡现在 |
| --- | --- | --- |
| 挂载方式 | `plugin.xml` → Extension Point 实现类 | 说明书 capabilities / hooks / ui / ai |
| 谁主动 | 平台调插件；插件也用公开 Platform API | **平台编排** `invoke(pluginId, capability)` |
| 执行位置 | 同 IDE 进程 | 进程外 CLI 为主 |
| 数据交给插件 | 同进程传宿主对象 | 受控 JSON（config / args） |
| 兼容 | since-build 等 | hostVersion + 包版本 |

**该学**：稳定具名口子、默认拒绝、槽位互斥、口子版本化。  
**别学歪**：把现有模型改成同进程 EP；方向不同——IDEA 是「插件长在宿主上」，质衡是「宿主雇佣外包进程」。

---

## 9. 「千奇百怪需求」口子不够时怎么办

1. 发现缺口 → 收进契约（新挂点 / UI 槽 / Host 白名单字段 / 报告槽 / 出站槽）→ 必要时升 `hostVersion`。
2. 真深改内核且官方自用 → **主仓模块**，不是第三方热装。
3. 私有化强定制 → 定制分支 / 官方交付模块，不要用「翻内脏」冒充插件生态。
4. 受控逃逸（仍优于翻 Bean）：只读投影 API、跑完 Webhook、质衡侧 worker。

接受：有些需求根本不是插件（换整套存储/鉴权 = 产品能力）。

---

## 10. 能力缺口怎么排（建议慢慢加）

口子级清单与拟增顺序见 **§2 / §2.11**（数据面查/改见 **§2.7**）。本节只排工程优先级，不重复枚举。

**先补契约已承诺的**（已落地）

- Prepare/Finalize 等挂点调度、Finalize `runOutcome`
- 拨钟 / exec-agent 验收、模板不可用占位

**再补运维**

- ~~卸包与贡献清理~~（已落地：清图 + 软删挂载绑定 + 勾选卸 CLI + 删插件目录中的包）
- 审计可查
- zip 校验和强制

**更后**

- 签名信任、自动更新、失败策略可配、开发者调试面

**继续不做**

- 公开商店、JAR 热装、插件间依赖、开放全局能力名录、任意查/写质衡库（同 §2.10）

一次做完不划算；横切能力（如 hostVersion）宜「先定策略、小步落地」。

---

## 11. 可能「像需要嵌进程」的业务（备忘）

引擎逐步同步改写、请求链鉴权/脱敏、报告深度定制、换存储 SPI、OEM、AI 同步摸未落库草稿等。  
多数仍可拆成：主仓模块，或 Host API + 进程外。  
只有「第三方热插改内核且不能改你们发版」才逼近 JAR——那是另一产品形态。

---

## 12. 一句话收束

- 被测面 / 多数质衡贡献面：**说明书 + Invoker + 子进程（或分机 HTTP 代跑）** 足够。  
- 出站：**质衡侧 worker + local-exec**，不是被测 CLI。  
- 扩展边界靠**加口子与 hostVersion**，不靠放开内部类。  
- JAR 热装能加深改宿主的天花板，但不是当前插件线的主杠杆；与 IDEA 对齐的是开口子哲学，不是同进程实现。
