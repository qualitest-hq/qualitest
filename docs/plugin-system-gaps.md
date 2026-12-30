# 平台插件系统：完备性缺口与补强建议

> **结论**：2.0 已落地一条可用的「被测旁 CLI + Invoker + 环境启用」主脊，能支撑存档点 / 执行代理等官方路径；但相对「完备插件平台」，仍偏**被测运行面骨架**，在信任分发、可观测、宿主侧扩展、作者体验、官方样本，以及**卸包/模板/另存等关联残留**上缺口明显。  
> **契约权威**：[platform-plugins.md](./platform-plugins.md) · **通道**：[platform-ops-exec-channel.md](./platform-ops-exec-channel.md) · **模板挂载**：[project-template.md](./project-template.md)  
> **本文角色**：缺口判定、**关联面清扫矩阵（§3）**、拟增口子、工程优先级；拟增写入契约前以本文排队。

---

## 1. 完备性怎么量

质衡插件刻意不是 Jenkins / IDEA 同进程 EP（理由见契约 [§7](./platform-plugins.md#7-非目标与扩展哲学)），而是：

| 面 | 期望形态 |
| --- | --- |
| 被测面 | 说明书 + 短命 CLI + `local-exec` / `exec-agent` |
| 质衡贡献面 | `ui` / `hooks` / `ai.tools` + 平台调度 `invoke(pluginId, …)`；协议入站由说明书 `ingress` 声明、宿主登记 |
| 信任模型 | 第三方默认不可信；禁止 JAR 进 JVM |

「完备」= 作者能稳定扩展、运维能审计信任、口子够用而不靠翻内脏——不是公网商店或热装内核。

### 1.1 已相对扎实

| 能力 | 状态 |
| --- | --- |
| 说明书 JSONC / `hostVersion` / 能力私有 / 禁止插件间依赖 | 契约 + 实现 |
| zip / 发现目录装包（含包内 `SHA256SUMS`）、环境启用、项目挂载、`configSchema` | 实现 |
| Invoker + `runtime.cli` + 通道推断（`local-exec` / `exec-agent`） | 实现 |
| 五枚举挂点（Prepare / Finalize+`runOutcome` / Checkpoint / Inspect / AwaitInput） | 实现 |
| `gate: destructive`、写效应同环境串行 | 实现 |
| `pluginAction` + palette、徽章/横幅、环境 Schema 表单、远程 ESM `panel.entry` | 实现 |
| 卸包：清图步骤、软删挂载/绑定、勾选卸 CLI、删插件目录 | 实现 |
| 官方存档点 CLI、执行代理链路 | 可用路径已通 |

---

## 2. 缺口总览（按维度）

状态：`已有` / `部分落地` / `缺口` / `刻意不做`。细口子见 **§3**。

### 2.1 信任、分发与版本治理

| 项 | 状态 | 现状 | 补强方向 |
| --- | --- | --- | --- |
| zip 装包 | 已有 | 解压 + 说明书登记；有大小上限 | — |
| `SHA256SUMS` 强制校验 | 已有 | 装包与发现只对照包内清单；失败 `PACKAGE_CHECKSUM_INVALID` | — |
| 签名 / 发布者信任 | 缺口 | 无 | 官方密钥或证书链；第三方可选信任名单 |
| 同 `pluginId` 多版本并存 | 缺口 | 再装覆盖同目录 | 明确覆盖升级 UX；或侧车版本 + 环境钉版本 |
| `configSchema` 升级迁移 | 缺口 | 校验有、迁移无 | `configSchemaVersion` + 迁移提示 |
| 被测 CLI 与包版本漂移 | 已有 | ping `version` 与说明书比对；环境页可检查并对照包版本与 CLI 版本，不一致时给出推送安装或安装脚本引导 | — |
| 自动更新 / 商店 | 刻意不做 | 文档非目标 | 保持；内部制品仓即可 |

### 2.2 可观测与运维面

| 项 | 状态 | 现状 | 补强方向 |
| --- | --- | --- | --- |
| Invoke 审计 | 已有 | 落库 `test_plugin_audit` + 侧栏「插件审计」；生命周期写操作同表 | — |
| Run 内 Prepare/Finalize 步 | 已有 | 跑流详情可见 | 与审计表对齐字段 |
| 开发者调试面 | 部分落地 | 审计详情已留入参摘要 / 脱敏 config / stdout 尾 | 独立轨迹页可后置 |
| 配额 / 并发声明 | 缺口 | 仅写锁串行 | 说明书或环境级限流 |
| 卸 CLI 不完整 | 部分落地 | 代理不可达 / 未勾选则残留 | 候选清单强化；`uninstall.sh` 引导 |

### 2.3 运行与通道

| 项 | 状态 | 现状 | 补强方向 |
| --- | --- | --- | --- |
| `local-exec` / `exec-agent` | 已有 | 环境推断 | — |
| SSH 通道 | 缺口 | 后置 | 有需求再开 |
| `runtime.placement: host \| sut` | 缺口 | 一律按被测 CLI 心智 | 出站/通知走质衡侧 worker |
| Host worker / `runtime.hostCli` | 缺口 | 无 | 与 placement=host 配套 |
| 挂点失败策略 | 缺口 | 默认 `fail_run` | 观察类默认 skip |
| 更细总闸（`network` / `exfil`） | 缺口 | 仅 `destructive` | 出站集成前再开 |

### 2.4 前端 / DX / 官方样本

| 项 | 状态 | 说明 |
| --- | --- | --- |
| Schema → 表单、远程 ESM 面板 | 已有 | — |
| invoke-table 列定义 | 部分落地 | 存档/造数等仍偏前端特判 → 应收进说明书 |
| 模板「包未登记」占位 | 部分落地 | 挂载编辑页有标；**流内 pluginAction / 另存路径**仍弱，见 **§3** |
| 第三方作者指南 / SDK / 契约夹具 | 缺口 | 无最小可运行教程与校验工具 |
| 存档点 / 执行代理 | 高 | 主路径可用 |
| 场景造数 | 中 | 仓在；与 demo 种子联动需熟悉运维 |
| 拨钟 | 中 | CLI 已有；同机/分机真机样板验收可仍算部分 |
| 网混沌 | 低 | 设计后置 |
| 仓名 `…-save-point` vs id `…-archive-point` | — | 对外名宜统一 |

### 2.5 产品边界（勿当债）

公网商店、JAR 热装、全局能力名录、`requires`/`inheritFrom`、每插件一种 `FlowNodeType`、任意质衡 SQL/写 API、直写画布、平台级被测 ORM、改质衡自身时钟/库、插件自报匿名路径或改安全链 —— **刻意不做**。缺能力优先加具名口子并升 `hostVersion`。

---

## 3. 关联面：生命周期与跨模块残留

> 插件不是孤岛。卸包 / 停用 / 模板种子 / 另存 / 画布 / AI / 流检查 / 历史 Run 会互相咬合。本节按代码现状列清扫矩阵与缺口。  
> 挂载种子契约另见 [project-template.md §1.3](./project-template.md)；卸包步骤见 [platform-plugins.md](./platform-plugins.md) 正文「卸包」。

### 3.1 卸包清扫矩阵（`PluginPackageUninstallService` + `PluginResidueCleaner`）

| 残留面 | 卸包时 | 说明 |
| --- | --- | --- |
| 全站 `test_flow`（`del_status=0`）上该 `pluginId` 的 `pluginAction` + 相连边 | **清** | 扫全部未删流，不限项目 |
| 内置节点 `snapshotBefore` | **条件清** | 仅当本包声明 `onCheckpoint`，且**全站**再无其它**已启用**包声明同挂点 |
| 项目挂载 `test_plugin_project_mount` | **软删** | 全站同 `pluginId` |
| 环境绑定 `test_plugin_env_binding` | **软删** | 含已停用行；`enabled→0` |
| 包登记 `test_plugin_package` | **软删** | `del_status=1` |
| 插件目录文件夹 | **硬删** | 唯一来源；重启发现不复活 |
| 被测 CLI（经代理） | **可选** | 勾选且代理可达才卸；失败进 `cliUninstallFailed`，**不回滚**质衡侧 |
| 项目模板 `templatePluginMounts` | **不级联** | 刻意：共享种子；编辑页标「包未登记」 |
| 项目模板 `templateFlows` 内 `pluginAction` | **不级联** | 见 §3.3 |
| 已软删流图（`del_status≠0`） | **不扫** | 恢复流后可能带回旧插件步骤 |
| 历史 Run / `step_details` | **不改** | 历史证据保留合理 |
| 项目 `inspectionProfile` 里插件合格码 | **不清理** | 目录项随包消失后，覆盖项可能成孤儿键 |
| AI / MCP `ai.tools` | **自然消失** | 目录只认 `listActive`；卸后不再贡献 |

**刻意不做级联模板挂载**是对的（多项目共享种子）。缺口在：**模板流图**与**另存携带 pluginAction** 缺少对等策略与作者提示。

### 3.2 停用 ≠ 卸包

| | 停用（环境） | 卸包（宿主） |
| --- | --- | --- |
| 绑定行 | 保留，`enabled=0` | 软删 |
| 图上 `pluginAction` | **保留**；即时灰显「插件不可用」 | **删除**节点与边 |
| `snapshotBefore` | **保留**；跑流时无存档挂点则跳过/按策略失败 | 条件清除 |
| 项目挂载 | 不动 | 软删 |
| UI / palette / AI tools | 摘掉（仅认启用集） | 全部消失 |
| config | 保留便于再开 | 随绑定软删 |

停用路径产品语义已通；须避免用户把「停用」当成「清图」。卸包对话框已能勾 CLI——停用侧无需清 CLI。

### 3.3 项目模板：挂载 / 流 / 另存 / Apply

**设计口径（已落地）**

- `templatePluginMounts` 只种子 **项目挂载**（`pluginId` + `mountJson`）：**不**装包、**不**写环境启用。  
- Apply：已有未删同 `pluginId` → 跳过；软删行 → **复活并覆盖** mountJson；包未登记 → **仍写挂载** + warning；包已登记但 mount 不合格 → warning 并跳过。  
- 模板编辑：`PrefabricatedPluginMountPanel` 对未登记行标「包未登记」，可用 JSON 文本保种。

**关联缺口**

| 场景 | 现状 | 风险 / 补强 |
| --- | --- | --- |
| 勾选模板进项目，依赖包未装 | 挂载写入 + warning；环境未启用 | 产品可接受；宜在建项回执/项目挂载页聚合成「待装包」清单，勿只散落 warning |
| 另存为模板且勾选含 `pluginAction` 的流 | `unbindGraphApis` **只改接口 id**，**不剥**插件步骤 | 模板流可能带出 `pluginAction`；他机 Apply 后节点灰显/跑流失败 |
| 另存勾选 `includePluginMounts` | 导出当前项目挂载 | 与流内插件步骤可能不一致（有步骤无挂载 / 有挂载无步骤） |
| 卸包后模板仍留 `templatePluginMounts` | 不级联（刻意） | 编辑页有「包未登记」；**导入模板包**到新实例时同理 |
| 模板画布可用性 | 按**已登记**包 palette 算；未登记则不可用 | 与可编辑画布「按环境启用」口径不同——须在 UI/文档写清 |
| 预制流是否允许 `pluginAction` | 无硬门禁 | 建议：另存时警告或可选剥离；或模板校验列出「依赖插件」 |

**结论**：挂载「无包可种」路径想清楚了；**流图依赖插件**这条线还没当成一等公民（缺依赖清单、另存剥离/警告、Apply 后引导装包+启用）。

### 3.4 画布与校验

| 场景 | 现状 |
| --- | --- |
| 环境未启用 / 步骤不在 palette | 卡片灰显；属性面板「插件不可用」；保存可拦；跑流 `NODE_CAPABILITY_UNAVAILABLE` |
| 缺 `paletteNodeId`、只留 `capability` | 不回退匹配；灰显 / 保存失败 / 跑流失败 |
| 投影未拉到（无环境等） | `loaded=false`，节点保持中性，不误报失效 |
| 切场景换环境 | 按**当前环境**启用集重算 palette / 徽章 / 可用性 |
| 宿主不兼容（`hostCompatible=false`） | 列表标示；挂点/通道跳过；Invoke 硬失败；**不**自动改 `enabled` |

缺口：模板流 / 导入图带插件步骤时，缺少「依赖插件：…（未登记/未启用）」汇总条（项目挂载页与画布顶栏均可挂）。

### 3.5 AI / MCP / 流检查 / 历史

| 面 | 现状 | 缺口 |
| --- | --- | --- |
| `ai.tools[]` | 仅项目上**可用**插件贡献；经 Invoker | 无「因停用/卸包工具消失」的会话提示 |
| 流检查 `ui.inspections` | 目录随已装/启用包聚合；合格码带 `pluginId` 前缀 | `inspectionProfile` 覆盖在卸包后可能留孤儿键（无害但脏） |
| `platform.graph.requiresPluginEnabled` | 存档类可检出「图依赖未启用」 | 与模板种子流配合时，建项后应尽早跑检查 |
| 历史 Run | 不改写 | 合理；报告里插件步失败码需人能懂 |

### 3.6 重装与软删复活

| 动作 | 行为 |
| --- | --- |
| 卸包后再装同 `pluginId` | 登记行 `del_status` 拉回 0，更新 manifest/指纹；**不**自动恢复环境启用 |
| 模板再 Apply | 可复活**项目挂载**软删行；仍不启用环境 |
| 期望再跑通 | 装包 →（挂载已有则跳过）→ 环境开总闸并启用 → 若图步骤已被卸包删掉需重拖 |

缺口：卸包回执已有 `flowsTouched` / `removedPluginActions`；**重装后无「一键恢复曾启用环境」**——可接受，但运维文档应写清三步。

### 3.7 执行通道与 demo 运维

| 面 | 现状 |
| --- | --- |
| 卸业务插件 vs 卸执行代理 | 代理是通道提供者；先卸业务再卸代理更稳妥（启用互斥已拦「第二个通道」） |
| CLI 残留 | 未勾选 / 代理不通 / 从未绑定的机器不追；靠 `uninstall.sh` |
| demo-host | compose / 推送 sdap·sdss / `artifact-public-base-url` 与插件目录耦合；换机演示须按 GUIDE 清单 |

### 3.8 关联面补强优先级（插入总序）

相对下文「建议补强顺序」，关联面建议插入 P1：

1. **另存/导出流含 `pluginAction`**：警告 + 可选剥离，或写出 `dependsOnPlugins[]` 元数据  
2. **建项/Apply 回执**：聚合「包未登记 / 未启用 / 流内插件步骤」待办  
3. **卸包影响预览**：候选外展示将改写的流数/模板命中数（模板不改，但可提示「N 个模板仍引用挂载」）  
4. **inspectionProfile 孤儿键**：目录刷新时温和清理或标「来自已卸插件」  
5. 项目挂载页「待装包」空态与跳转插件管理  

---

## 4. 拟增口子总表

只列**平台侧口子**（宿主何时回调、贡献挂哪、给什么上下文）。各插件私有 `capabilities` 名不是平台口子。

状态：`已有` = 契约已写；`部分落地` = 契约有、实现未齐；`拟增` = 未进契约，落地可能升 `hostVersion`；`不做` = 明确拒绝。

### 4.1 跑流挂点（hooks）

**原则**：枚举少、Context 富；控制类 vs 观察类分开；跑后集成优先 Finalize + `placement=host`（或 Webhook），勿为企微/邮件各开挂点；真改引擎语义 → 主仓，不堆 hook 名。

#### 控制类（可改被测 / 默认可 `fail_run`）——现有五枚举

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `onRunPrepare` | 已有 | 跑前 |
| `onRunFinalize` | 已有 | 无论成败；Context 带 `runOutcome` |
| `onCheckpoint` | 已有 | 快照 |
| `onFlowInspect` | 已有 | 与 `ui.inspections` 配合 |
| `onAwaitInput` | 已有 | 等人输入 |

用 Finalize 吃掉 `onRunFailed` / `onNotify`，不必再开终态专用枚举。

#### 观察类（拟增；默认只读、失败宜 skip）——最多再加两枚

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `onStep` | 拟增 | `phase: start\|end`、节点信息、可选 `assertionFailed` / `retried` |
| `onHttpExchange` | 拟增 | HTTP 完成后只读观察；**不**给改写请求权 |

不再单列：`onStepStart`/`onStepEnd`（并入 `phase`）、`onAssertionFailed`/`onRetry`/`onBranch`（Context 标志或 Webhook）、`onRunFailed`/`onNotify`（Finalize）。

### 4.2 运行入口与通道

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `Invoker.invoke(pluginId, …)` | 已有 | 唯一执行入口 |
| `local-exec` / `exec-agent` | 已有 | 见通道专文 |
| `runtime.cli` | 已有 | bin / pingArgs / argMap |
| `runtime.placement: host \| sut` | 拟增 | 出站用 host，禁止误推 SUT |
| `runtime.hostCli` / Host worker | 拟增 | 与 placement=host 配套 |
| `ingress` 宿主登记 | 契约已留口 | 说明书只声明 `protocol` + `listen`（`http` \| `port`）；宿主开监听 / 登记路由。实现后置。见 [platform-plugins.md §2.9](./platform-plugins.md) |
| `{protocol}-entry` 真入站 / codec / 交付 | 后置 | 引擎仅 type 识别；与 `ingress` 同一列车，不塞进 2.0 存档点验收 |
| 插件自报 `anonymousPaths` / `permitAll` | 刻意不做 | 不可信包不得改安全链；HTTP 核心入站见 [flow-contract-2.0.md §5.3.2](./flow-contract-2.0.md) |

### 4.3 总闸与失败策略

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `gate: destructive` | 已有 | ↔ `allowDestructiveReset` |
| `hostVersion` | 已有 | 装包/启用/Invoke |
| `gate: network` / `exfil` 等 | 拟增 | 出站外发 |
| 挂点失败策略 skip / continue | 拟增 | 现默认 fail_run |

### 4.4 界面与画布

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `uiSlots` / `ui.chrome` / `ui.env` / `ui.palette` / `ui.inspections` | 已有 | 见契约 |
| banner 自动补槽 | 已有 | — |
| `ui.report.sections` | 拟增 | 报告页插入段落 |
| `env.tab.*` / `project.settings.*` | 拟增 | 环境页签 / 项目设置贡献 |
| 画布节点角标 / 边提示 | 拟增 | 只读装饰 |
| 跑流时间线 / 审计步展示贡献 | 拟增 | 自定义呈现 |
| 模板「插件不可用」占位加强 | 拟增 | 前端；关联面见 §3.3 |

### 4.5 AI / 助手

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `ai.tools[]` | 已有 | 经 Invoker；约定不直接改图 |
| Tool 分级（只读 vs 会 Invoke） | 拟增 | 分闸与授权展示 |
| `onFlowAssist` | 拟增 | 补上下文；改图仍走 Staging |

### 4.6 配置、挂载与 Context

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| `configSchema` / `projectMount` / `argsSchema` | 已有 | — |
| Host/Context 白名单推送 | 部分落地 | envId、runId、projectId、pluginId、capability、args、envConfig、projectMount、受控 audit；键集仍收紧 |
| Secret 槽声明 | 拟增 | 平台注入；禁止进流程图 |
| `configSchema` 版本与迁移提示 | 拟增 | — |

### 4.7 数据面

分清**被测数据**（本包 capability + CLI，**不做**平台级通用 SQL）与**质衡平台数据**。

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| Invoke Context 推送 | 部分落地 | 被动、非通用查询 |
| `host.read.runSummary` / `failures` | 拟增 | 优先 |
| `host.read.flowMeta` / `envBindings` / `auditSlice` | 拟增 | 其后 |
| 附件 / 证据回写到 run | 拟增 | CLI 产物挂当次 run |
| Staging 提案（改图意图） | 拟增 | 不直写画布 |
| 写本包 env config / mount（经平台 API） | 拟增 | 鉴权 + 仅本 pluginId |
| 直写用例/流定义/成员；任意质衡写接口 | **不做** | — |

投影 = **命名资源 + 过滤参数**，不是开放 SQL / 任意 REST。

### 4.8 结果、导出与集成

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| 写审计（Invoke 路径） | 已有 | 落库可查；生命周期写操作一并记账 |
| `export.providers` / `onExport` | 拟增 | 自定义导出 |
| 失败证据包钩子 | 拟增 | 可与附件回写衔接 |
| 平台 Webhook 事件名录 | 拟增 | 跑完/失败等 |
| 出站集成（企微/邮件/Jira） | 拟增 | 配 placement=host |

### 4.9 治理

| 口子 | 状态 | 说明 |
| --- | --- | --- |
| 启用/停用/卸包清理 | 已有 | 关联残留见 §3.1；模板挂载刻意不级联 |
| SHA256 强制校验 | 已有 | 装包 / 发现只验包内 `SHA256SUMS` |
| 签名 / 发布者信任 | 拟增 | — |
| 配额/并发声明 | 拟增 | — |
| 插件开发调试面 | 拟增 | — |

---

## 5. 为何「现在不算完备」

```text
有：装 → 启用 → Invoke → CLI（同机/代理）→ 画布步骤/徽章
缺：签名信任链、宿主侧 placement、观察/报告/出站口子、
    作者脚手架与契约测试、官方样本齐套（混沌；拨钟 CLI 已落地）、
    模板/另存/卸包关联面的依赖清单与作者提示
```

更像 **2.0 被测配合运行时**，不是完整的 **插件产品平台**。

---

## 6. 建议补强顺序

### P0（完备底线）

1. ~~Invoke **审计落库 + 可查 UI**~~（已落地：含生命周期写操作）  
2. ~~装包 **SHA256 强制校验**~~（已落地：zip 装包与发现扫描均验包内 `SHA256SUMS`）  
3. ~~**官方拨钟 CLI** 落地~~（已落地：Go CLI + Prepare `prepareAt` + 分机按约定目录代跑）  
4. ~~环境页：包版本 vs CLI ping 版本对照与升级引导~~（已落地：环境页「检查 CLI 版本」）  

### P1（扩展面 + 关联残留）

5. 另存/Apply：**pluginAction 依赖提示**（警告 / 可选剥离 / `dependsOnPlugins`）  
6. 建项回执 + 项目挂载页：**待装包 / 未启用**聚合待办  
7. 卸包影响预览（流改写数 + 模板仍引用挂载数）  
8. `runtime.placement` + host worker（出站/通知挂 Finalize）  
9. 挂点失败策略可配（观察类 skip）  
10. 只读 Host 投影（先 `runSummary` / `failures`）  
11. `ui.report.sections` **或** 失败证据/附件回写  
12. invoke-table 列定义收进说明书  

### P2（生态与深化）

13. 最小脚手架 + 契约校验 CLI + 作者指南  
14. Secret 槽、更细 gate、Webhook；inspectionProfile 孤儿键清理  
15. `onStep` / `onHttpExchange`  
16. 网混沌官方包  
17. AI tool 分级与（可选）`onFlowAssist`  

### 后置

SSH 通道、签名信任链、多版本并存、公开商店、JAR 热装。

横切（如 `hostVersion`）宜先定策略、小步落地；一次做完不划算。

---

## 7. 文档关系与落地动作

| 文档 | 关系 |
| --- | --- |
| [platform-plugins.md](./platform-plugins.md) | 现行契约；卸包步骤；拟增写入后更新 §10 检查表 |
| [project-template.md](./project-template.md) | `templatePluginMounts` Apply / 卸包不级联 |
| [platform-ops-exec-channel.md](./platform-ops-exec-channel.md) | 通道协议；SSH / placement 落地时同步 |
| [ROADMAP.md](../ROADMAP.md) | 产品排期 |

落地某缺口：改契约（必要时升 `PluginHostVersion.CURRENT`）→ 实现 → 更新契约检查表 → 本文将对应行标「已有」或删除。

---

## 8. 一页自检

- [x] 第三方 zip 不验哈希也能进生产装包面吗？→ 今日：**不能**（缺清单或摘要不符即拒装）  
- [ ] 破坏性 Invoke 能否在产品 UI 按环境/插件查出？→ 今日：**基本不能**（只有日志）  
- [ ] 能否不做被测 CLI、只在质衡机发企微/Jira？→ 今日：**无一等公民路径**  
- [ ] 新同事能否一天内写出并启用最小第三方插件？→ 今日：**难**  
- [ ] 拨钟 / 混沌是否可作为官方样板演示？→ 今日：**部分**（拨钟 CLI 已落地，真机跑通前样板演示仍不算齐；混沌后置）  
- [ ] 另存含 `pluginAction` 的流到模板，他机 Apply 后是否有依赖提示？→ 今日：**基本没有**  
- [ ] 卸包是否误清项目模板挂载种子？→ 今日：**不会**（刻意）；模板编辑能否看出未登记？→ **能**  
- [ ] 停用后图步骤是否还在、仅灰显？→ 今日：**是**（与卸包删节点区分清楚）  

若关键项仍为否定 → **脊骨可用，系统未完备**。
