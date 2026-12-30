# 测试流契约 2.0（设计草案）

> **状态**：设计草案（**核心拍板已收束**）· 建议产品版本 **2.0.0**。  
> **落地**：批 1a～5 主链、画布/MCP、开箱种子/子流模板与存档点样本路径已在 `feat/flow-2.0` 对齐；`pluginAction` 可跑；协议入口**仅 type 识别骨架**（交付 / codec **后置**）；`graph schemaVersion=2`；正式 **v2.0.0** tag 在开箱验收清单绿后打。  
> **开放入站对外面（已拍板）**：后端同端口、按已保存 `http-entry` 的 `method + path` **注册放行**，对外 path 保持第三方原样。见 §5.3.2。
> **产品切口**：**流契约 2.0 + 平台插件**同发大更新（不是「先发流、插件另版」）。  
> **范围**：入参 / 出参、入口形态、返回与收束、入口说明、与插件边界。  
> **产品版本**：**2.0.0**（流契约重建 + 插件体系同发）；Flyway 空库仅 **`V1__baseline`**（含 2.0 模板种子）；不做旧图热升。

---

## 0. 用名（全文唯一）

| 中文 | 英文 / 符号 | 是什么 |
|------|-------------|--------|
| **入口** | **entry** | 图的开始节点类；一次 Run 只从一个入口进入 |
| 场景入口 | `scenario-entry` | 人跑 / 套件 |
| 子流入口 | `subflow-entry` | 被父流调用 |
| HTTP 入口 | `http-entry` | 开放入站 |
| 协议入口 | `{protocol}-entry` | 插件贡献，如 `tcp-entry` |
| **返回** | **`http-return` / `subflow-return`** | 按入口种类拆开：从 `data.from` 晋升到 `out` 并立刻写出/挂载（见 §4.1）；**默认不结束路径**。场景图**不提供**返回节点 |
| **收束** | **settle** | 引擎概念（**非画布节点**）：路径走尽（含隐式扇出各臂跑完）后结束；写 Run；**默认不再写出**（开放/子流已在返回节点做过）。**唯一例外**：整次从未执行返回节点时，用入口**兜底出参**交付一次（见 §4.3） |
| **出参** | **`out`** | 运行时对象：`status` / `headers` / `body`；**回什么由它说了算** |
| **入口兜底出参** | **`fallbackOut`** | 挂在 **HTTP / 子流入口**上的**一份**默认失败 `out`；仅当整次 Run **零次**返回节点时，在**收束**交付；不是响应表 |
| **入参** | **`in`** | 运行时入参；形状挂在各入口上 |
| **入口说明** | entry doc / `doc` | 挂在**入口节点**上的可选 Markdown；给人看，不参与跑流 |
| **入口种类** | **`entryKind`** | `scenario` / `subflow` / `http` / 协议短名 |
| **入口节点 id** | **`entryNodeId`** | 本图具体哪个入口节点 |
| **触发源** | **`run.trigger`** | 谁发起的这次 Run（与 entryKind 正交；见 §2.1.0） |

角色：`entry` | `return`。并行靠**多出边隐式扇出**，无独立并行节点类型。  
类型（平台）：`scenario-entry` | `subflow-entry` | `http-entry` | `http-return` | `subflow-return`。  
（无裸 `return`；无 `scenario-return`——场景自然走尽即可；多种业务回法靠 IF 各臂接到对应返回节点。）

**不做**：必选的「成功/失败响应表 / 响应目录」。入口**不**声明回法清单；开放 / 子流只允**一份**兜底出参防漏网，多种业务回法仍靠图内返回节点。

---

## 1. 为什么要升到 2.0

对外契约需要一份能说清楚的统一模型：

- 入参 / 开放入站进 **入口节点**，不靠侧栏大块 meta 拼出来  
- 写出与子流挂载统一走运行时 **`out`**（Assign 打包 + 返回节点 `from` 晋升）  
- 场景 / 子流 / HTTP 入口语义不同，各有专属节点与配置面  

2.0 口号：

**契约进入口；回法看出参；说明手写可选；路径结束按 entryKind 收束；协议可插件。**

### 1.1 返回与收束

| 概念 | 做什么 | 图停不停 |
|------|--------|----------|
| **返回** | 定稿当前 `out`；按 `entryKind` **立刻写出/挂载**（开放回包、子流挂父） | **默认不停**，后面还能断言 |
| **收束** | 路径走尽（含扇出各臂跑完）；写 Run；默认不再写出；**零次 return** 时用入口兜底交付一次 | **停** |

- 进用入口；走到无后继即收束（扇出则各臂依次跑完）。  
- 多入口共用中段；业务分道用 IF；**真并行**各臂可同时跑；入口差异用 `run.entryKind`。  
- **返回时立刻写出、图继续**（已拍板）：先回包/挂载，再断言；断言失败不影响已写出的内容。  
- **整次 Run 的返回节点次数**（已拍板）：开放/子流**至多一次**（零次 → 入口兜底；多于一次非法）；场景**不画**返回节点；见 §2.2、§4.3。

---

## 2. 目标图景

| 节点角色 | 干什么 |
|----------|--------|
| **场景入口** | 选环境、灌场景入参；可选写入口说明（**无**对外兜底出参） |
| **子流入口** | 声明本流被调用时收哪些入参；**须**挂一份兜底出参；**不**声明回法表 |
| **HTTP 入口** | 即开放入站（**无**「是否开放」开关）；method、path、请求格式、入参形状、环境；**须**挂一份兜底出参；可选写入口说明。`path` 是第三方原样业务 path，不写平台前缀 |
| **业务节点** | HTTP / 条件 / Assign / … |
| **隐式扇出** | 非 condition 多出边各臂都走（§2.2.2） |
| **返回** | 定稿 `out` 并立刻写出/挂载；默认不结束 |

路径自然结束 → **收束**。

平台基本项：入口、入参形状、出参 `out`、返回、收束、入口兜底出参（HTTP/子流）、可选入口说明。  
插件：`{protocol}-entry` + codec + 登记该 kind 的交付（return / 零次时的兜底）。平台错包内置。

### 2.1 多入口

- 只有入口可作开始；一次 Run 只进一个入口。  
- 多 HTTP 入口：登记/路由唯一键 **method + path**（已拍板；不含 host/query）。**同一项目内不许两条同时可跑**——同流多入口、不同流之间冲突都不行；冲突则**保存放行、画布/列表标错、开跑硬拦**，不做后注册覆盖。见 §5.3.1。  
- 多场景入口：**每个场景入口自带场景子集**（环境 + `inSeed`）；点画布入口节点后再选该入口下的场景并点跑。不做流级共用大列表。  
- 子流入口：默认一图一个；多个时父节点指定进哪个。  
- 从入口应能走到无后继末端。  
- **新建流**：**完全空白**，不预置任何入口；用户自己拖场景 / HTTP / 子流入口（向导可后置，不强制落盘骨架）。

### 2.1.0 入口开始标识与触发源

开跑注入只读（均在 `run.*`，供 Condition / 脚本 / 占位）：

| 字段 | 含义 |
|------|------|
| `entryKind` | 从哪种入口进 |
| `entryNodeId` | 具体哪个入口节点 |
| `trigger` | **谁触发的这次 Run**（首版就要） |

`trigger` 枚举（短名稳定；展示名落地见 `RunTrigger`）：

| 短名 | 展示名 | 典型来源 |
|------|--------|----------|
| `ui` | 画布 | 画布人手点跑 |
| `suite` | 套件 | 套件串跑 |
| `http` | 开放 HTTP | 开放 HTTP 握连接入站 |
| `mcp` | MCP | MCP `run_test_flow` 等 |
| `subflow` | 子流 | 父流子流节点调起 |

（`ci` 等管线触发：**有正式 CI 集成后再加回**枚举与本文表。）

与 `entryKind` **正交**：例如人手跑场景入口 → `entryKind=scenario` + `trigger=ui`；开放入站 → `entryKind=http` + `trigger=http`；套件串跑场景 → `entryKind=scenario` + `trigger=suite`。

Condition 示例：`run.entryKind`、`run.entryNodeId`、`run.trigger`。  
**收束 / 写出仍只看 `entryKind`**，不靠 `trigger`，不靠结束类节点。

### 2.1.1 运行配置进画布

- **场景**：挂在 **场景入口** 上的场景子集（`envId` + `inSeed`）；可选 `inSeedKeys` 提示。  
- **开放 HTTP**：**HTTP 入口**（`method` + `path`、`inputShape` 三节、一份完整 `fallbackOut`）；有该节点即开放入站。对外 URL 见 §5.3.2。  
- **子流**：**子流入口** `inputDecl` + 业务对象 `fallbackOut`；父 **Subflow** 用 `inputs` 灌子 `in`，定稿出参在 **`return` 时整包挂** `nodes.<子流节点id>.out`。  
- 侧栏最多总览（节点库 / 参数库 / 运行库）；选入口与点跑在场景入口节点属性。三种入口入参声明字段**分治**（§4.2），不统一成一份 `fields`。

### 2.1.2 说明给人对着看（不是从流里抽表）

- **不**从画布自动抽出「成功/失败响应表」当文档。抽也不全，还得备注。  
- **说明挂在入口节点上**（`data.doc` 或等价字段，可选 Markdown）：对接注意、changelog、举例……**不写也行**。  
- **不做**独立文档资源表；多入口 = 多篇，各挂各的节点。  
- 详情页：**主看当前入口的说明**；用户**切换入口**即换篇；旁路可只读展示该入口请求配置（method/path/入参树），不当「抽出来的完整 API 说明书」。  
- **分享深链（本次不做，前期记下）**：理论上详情 URL 应能带上入口（如 entryNodeId / method+path），打开即落在那一套说明；首版只做页内切换，不做分享链接。  
- **不做 OpenAPI（等）导出**：对接看入口说明即可（复制粘贴各篇，或让 MCP/AI 读图）；不维护、也不从「响应表」生成规格文件。

### 2.2 返回与收束

| 概念 | 作用 |
|------|------|
| **返回** | 定稿 `out`；按 `entryKind` **立刻写出/挂载**；**默认不结束** |
| **收束** | 走尽（含扇出各臂）→ 写 Run；默认不再写出；**零次 return** 时用入口兜底交付一次 |

硬约束：

1. **回什么 = 出参 `out`**（status / headers / body）；不靠响应表选型。业务多种回法靠图内 `return`；入口只多**一份**兜底防漏网（§4.3）。  
2. 一次 Run 一个入口；须能自然结束（或失败/平台错包中止）；**支持隐式扇出**（非 condition 多出边各臂都跑）。  
3. **`return` 时立刻按 `entryKind` 写出/挂载**，图继续；已交付过则收束**不再**写第二遍。  
4. **整次 Run 的 `return` 执行次数**：  
   - **开放 / 子流**：**至多一次**（多于一次非法）。**零次** → 收束用该入口 `fallbackOut` 交付一次，Run **仍记失败**（未定稿 / 缺 return）。  
   - **场景**：**不画**返回节点（无对外兜底；分支用 IF）。  
   不限于「同一条线」——并行各臂合计也算。  
5. **图上多个 `return` 节点何时合法**：  
   - **IF 互斥臂**：各臂可各有一个 `return`（运行时只走一臂 → 仍只执行一次）。某臂漏画 return → 走该臂时零次 return → **入口兜底**（画布不额外提示；不强制每臂都有 return）。  
   - **真并行域**：并发臂上**静态至多一臂**的可达子图含 `return`；两臂都带 → **挂图异常**（见下「保存 / 画布 / 开跑」）。  
   - 同一条顺序路径上两个 `return`（含中间夹断言）→ **挂图异常**。  
6. **并行双末端合法**：各臂可各自走到尽头；不要求每条臂都经过 `return`（无 return 的臂只做事；写出/挂载由那唯一的 `return` 臂负责，或整次零次时走兜底）。

**挂图异常（拓扑非法 / 配置残缺）与落盘**：

- **允许保存**（半成品、协作中途可落盘）。  
- **画布展示异常**（生效 `ERROR` / `WARNING` 可见）。  
- **不允许开跑**（人跑 / 开放入站 / 子流：生效 `severity=ERROR` 才硬拦；`WARNING` 只提示）。  
- **被拦时仍要有返回**：开放 HTTP 写平台错误响应（不挂起、不空回）；子流按该子流入口 `fallbackOut` 挂父（未配置则默认 `{body:{code:"NO_RETURN",…}}`），父侧读 `nodes.<id>.out` 有值。  
- **路由占用冲突不再保存硬拦**：保存放行、列表标 error，开跑与入站硬拦（见 §5.3.1）。  
- **校验收口**：`POST /project/testFlow/validate?stage=canvas|save|run|ingress|subflow` 返回统一 `issues[{code,severity,stage,nodeId,message}]`。`severity` 为 `ERROR` | `WARNING`（静态不确定项静默不返回；`OFF` 生效后不出现）。画布/开跑以前端消费该接口为准，本地只做 JSON/节点 id/边端点地板。`stage=canvas` 走 `validateJson(raw)`（保留未知键/边多余字段）；body 可带 `deferTopology=true`（Staging 有未确认边时延后开始节点等拓扑硬拦）。生效严重性与硬拦文案**只**经 `FlowGraphValidateService`（就绪原料由 `FlowRunReadinessGate` 产出，不再自行 finalize）。

#### 状态与门禁矩阵（Stage × CODE）

**三条产品门槛（与 severity 正交）**

| 门槛 | 规则 |
|---|---|
| 画布展示 | 生效仍返回的 `ERROR` + `WARNING` 都进校验条；**不**挡 Staging ✓ / 保存 |
| 保存硬拦 | **仅**解析地板 `GRAPH_JSON_INVALID` |
| 开跑硬拦（人跑 / 入站 / 子流） | 生效 **`severity=ERROR`** 才硬拦；`WARNING` 只提示 |

**生效 severity 从哪来**

| 来源 | 说明 |
|---|---|
| 解析地板 | `GRAPH_JSON_INVALID`：**固定 ERROR**；**不进**流检查目录；不能被 `inspection_profile` 改级/OFF |
| 流检查目录 | 内置码 + 插件说明书码；项目设置可改为 `ERROR` / `WARNING` / `OFF`；表中「默认」指未覆盖时的内置/说明书默认；**生效值 = 目录默认 ∪ 项目覆盖** |
| 未知插件检查码 | 无目录定义时默认 **WARNING**（避免漏登说明书意外硬拦）；有说明书则以说明书为准 |

含义对照：`ERROR` = 开跑硬拦；`WARNING` = 校验条提示、不拦跑；`OFF` = 不返回。UI 须区分错误与警告，不可把 WARNING 画成/说成「错误」。

托管头**仅运行期**按项目鉴权配置补上节点请求；设计期不写入节点；节点 `requestValue.headers` 显式写的头优先，`requestValue.auth` 可覆盖接口鉴权。无 soft 提示码。

**按 stage 跑哪些收集器**（有才可能出对应码）

| 收集器 | canvas | save | run | ingress | subflow |
|---|---|---|---|---|---|
| 图解析地板 | ✓ | ✓ | ✓ | ✓ | ✓ |
| 图结构 / 路由 / 鉴权就绪 / 断言路径 / API 语义 | ✓ | — | ✓ | ✓ | ✓ |
| 插件 **platform.***（平台侧、不启插件进程） | ✓ | — | ✓ | ✓ | ✓ |
| 插件 **Invoke**（`INSPECT_INVOKE_FAILED` 等） | — | — | ✓（需 `testProjectEnvId`） | **—**（入站不传环境，故意跳过） | ✓（需环境） |

**CODE 表**

| CODE | 默认 severity | 可 profile | canvas | save 硬拦 | run 硬拦 | Staging ✓ / submit |
|---|---|---|---|---|---|---|
| `GRAPH_JSON_INVALID`（文本不成 `GraphJson`） | ERROR（固定） | 否 | 有 | **是** | **是** | submit 地板拒收 |
| `GRAPH_STRUCTURE`（拓扑/字段；可 `deferTopology`） | ERROR | 是 | 有 | 否 | 生效仍 ERROR 才拦 | 不挡 ✓；submit 仅 id 地板 |
| `ENTRY_ROUTE_CONFLICT` | ERROR | 是 | 有 | 否 | 同上 | 不挡 |
| `ASSERT_PATH` | ERROR | 是 | 有 | 否 | 同上 | 不挡 |
| `RUN_READINESS_AUTH` | ERROR | 是 | 有（开跑前可见，不挡存） | 否 | 同上 | 不挡；`AUTH_LOGIN_FLOWKEY_COLLISION` 等为 **message 前缀**（非独立 CODE，不可单独 profile）；缺凭证**不再**产出 `AUTH_TOKEN_MISSING`，真跑占位失败 |
| `API_MISSING` | ERROR | 是 | 有 | 否 | 同上 | 不挡 |
| `ORPHAN_PARAM` | **WARNING** | 是 | 有 | 否 | 默认不拦；改成 ERROR 才拦 | 不挡 |
| `EXTRACT_PATH_MISSING` | **WARNING** | 是 | 有 | 否 | 同上 | 不挡 |
| 插件 `platform.*`（挂载/启用等平台求值） | 说明书默认 | 是 | 有 | 否 | 生效仍 ERROR 才拦 | 不挡 |
| `INSPECT_INVOKE_FAILED`（及 `插件id/INSPECT_INVOKE_FAILED`） | **WARNING** | 是 | **无**（仅 run / subflow；ingress 不做 Invoke） | 否 | 默认不拦；改成 ERROR 才拦 | 不挡 |

改行为时同步改本表与 [ai-staging.md §5](./ai-staging.md)。

### 2.2.1 典型画法

```text
顺序：
… → Assign 写入 `flow.out`（或 `scope=out`）→ return（晋升 + 立刻写出/挂载）→ 断言 →（收束：只收尾）

IF 互斥（图上可有多个 return 节点；业务失败也宜各画 return）：
IF
├─ 成功 → return → …
└─ 失败 → return → …

漏网（某臂忘了 return / return 被跳过）：
… → 收束：用入口 fallbackOut 交付一次；Run 记失败

隐式扇出（整次合计一个 return）：
某节点多出边
├─ 臂A：旁路校验 / 准备工作 → 尽头（无 return）
└─ 臂B：组 out → return（写出）→ 断言 → 尽头
（各臂依次跑完即收束；无独立 join 节点）
```

非法：扇出两臂都带 `return`；或 `return → … → return`（同序第二次）。  
断言失败在 return 之后：客户端/父流**已收到**写出内容；本 Run 仍记失败。  
故意的业务失败包（如 401）仍应图内 `return`；兜底文案宜像「未执行到返回」，**不要**拿兜底冒充业务码。

### 2.2.2 隐式扇出（多出边全走）

与 **IF（`condition`）互斥二选一**不同：非 condition 节点若画出多条出边，**各臂都跑**（首版单线程依次执行）。

| 项 | 定法 |
|----|------|
| **画法** | **普通节点多出边**即扇出；**不设**独立 `fork`/`join` 节点 |
| **IF vs 扇出** | `condition` = 只走一臂；其它节点多出边 = 各臂都跑 |
| **多入边** | 每个前驱到达都执行一遍（不等齐）；两臂汇入同一断言会跑两次，允许 |
| **return** | 同一扇出点下静态至多一臂含 `return`；设计期硬拦并在页面提示 |
| **一臂业务失败** | **其它臂照常跑完**；任一侧失败 → 整次 Run 可记失败 |
| **等齐后只跑一次** | **不做**；需要时改串行或收尾只挂一臂 |
| **`flow` 写冲突** | 两臂勿抢写同一 `flow` 键；冲突时顺序不保证 |
| **Input** | 某臂遇到 Input → 整次 Run 暂停（首版不做多臂续跑状态机） |

### 2.3 协议插件

`{protocol}-entry` + codec + 登记收束；未登记则无法正常收束。

协议入站由**宿主**登记，不由插件改安全链或自报匿名路径。HTTP 入站仍是核心，走 §5.3.2 的同端口注册放行。非 HTTP 协议由宿主按说明书 `ingress.listen=port` 开监听。口子见 [platform-plugins.md](./platform-plugins.md)；真入站 / codec / 交付登记仍后置。

### 2.4 二进制（设想）

`return` 写出时对完整 `out` 做 codec；业务图尽量不碰裸字节。

### 2.5 图节点壳（持久化）

画布与 `graph_json` 中每个节点统一为（**字段字典权威**：[test-flow-nodes.md](./test-flow-nodes.md)；此处只钉契约壳）：

```jsonc
{
  "id": "<唯一 id>",
  "type": "<FlowNodeType>",
  "name": "<展示名，必填>",
  "position": { "x": 0, "y": 0 },
  "data": { }
}
```

- **`name`**：节点顶层必填；Run 步骤名与画布标题共用；写在节点壳，不落在 `data`。  
- **`data`**：仅存该 `type` 的业务配置；不含画布 UI 状态字段（如 `selected` / `dragging`）。卡片副标题由前端根据 `type` + `data` 运行时计算，不落盘。  
- **`meta`**（图顶层）：见 [test-flow-nodes.md「图外壳」](./test-flow-nodes.md)。

### 2.5.1 校验响应 `issues[]`

`FlowIssue`（`validate?stage=canvas|save|run|ingress|subflow`）。配置层 `OFF` 不会进入本数组。

```jsonc
{
  "issues": [
    {
      "code": "RUN_READINESS_AUTH",       // 核心短码，或「插件id/短码」
      "severity": "ERROR",                 // ERROR | WARNING
      "stage": "RUN",                     // CANVAS | SAVE | RUN | INGRESS | SUBFLOW_CALL
      "nodeId": "n_login",                // 与节点无关时可为 null
      "message": "AUTH_LOGIN_FLOWKEY_COLLISION: …"
    }
  ]
}
```

Stage × CODE 总表见 §2.2；项目覆盖见 `inspectionProfile`（[project-summary.md §2](./project-summary.md)）。

---

## 3. 三层失败

| 层 | 含义 | 调用方 / 父流看到什么 |
|----|------|------------------------|
| **平台挂了** | **没进图**（或进图前被拒）：path 未登记、图坏、槽满、**入参形状不符**、写出失败等 | 引擎 / 握连接**平台错包**（404/400/502/503…） |
| **未命中 return** | **进了图**，整次零次 `return`（漏画、被跳过、提前走尽等） | 入口 **`fallbackOut`** 交付一次；Run / 父步**仍失败** |
| **业务结果** | 已进图且命中 `return`；成功或业务失败 | 图内定稿 `out`（立刻写出/挂载）；其后断言失败不改已交付内容 |

平台错包**不配在入口上**。入口负责接请求 +（HTTP/子流）一份兜底出参。  
**入参形状不符**（缺必填、类型对不上等）→ **平台 400**，**不进图**（已拍板；不是业务 `out`）。  
业务鉴权失败（含 401）属**业务结果**，图内组 `out` + return；**不是**入口硬拦，也**不要**靠兜底冒充。  
要对人说清的业务码/状态 → 写在**入口说明**里，或靠对接方看实际 `out`；**不**强迫维护机器响应表。

---

## 4. 出参与入参（无响应表）

### 4.0 三组运行时桶：`in` / `out` / `flow`

跑流时三套对象**互不混写**；占位符前缀一一对应：

| 桶 | 占位符 | 含义 |
|----|--------|------|
| **`in`** | `{{in.*}}` | 本次 Run 入参（场景 `inSeed` / 开放请求 / 子流父侧 `inputs` 灌入） |
| **`out`** | `{{out.*}}` | 定稿出参（`status` / `headers` / `body`）；返回节点晋升后写入，对外交付读它 |
| **`flow`** | `{{flow.*}}` | 本条 Run 业务变量（extract、Assign、Input 等） |

**打包出参（Assign）**：默认 `scope` 写 `flow`。常见做法是把整份回包对象写到 **`flow.out`**（`name: "out"` 且 `op: "set"`，`value` 为含 `headers` / `body` 等的对象字面量）。也可继续用 **`scope: "out"`** 逐键写 `ctx.out` 的 `status` / `headers` / `body`——与 `flow.out` 二选一或组合使用均可。

写出/挂载时机：

- **命中 `return`**：按 `data.from` **晋升**到 `ctx.out` 后立刻按 `entryKind` 交付；收束不再写。  
- **零次 `return`（仅 HTTP / 子流）**：收束时用入口 **`fallbackOut`** 交付一次（§4.3）。  
- **场景**：无对外写出（无兜底）。

定稿出参形状（晋升后 `ctx.out`）：

| 字段 | 含义 |
|------|------|
| `status` | HTTP 状态（开放写出用；`http-return` 可在节点上覆盖，见 §4.1） |
| `headers` | 响应头 |
| `body` | 正文 |

**响应 `Content-Type`（入口不选手填）**：

1. `out.headers` / 兜底里已有 `Content-Type` / `content-type` → 用它；  
2. 否则开放写出时默认 **`application/json;charset=UTF-8`**（平台错包同此）。  

要 XML/其它类型 → 在打包对象或 `scope: "out"` 赋值里写进 `headers`，不在 HTTP 入口另开「响应类型」配置项。

### 4.1 返回节点（按入口拆 type · 晋升 + 交付）

**返回 = 从 `from` 晋升整包到 `ctx.out` + 立刻交付**，不是字段编辑面板。回包内容由前面的 Assign / 脚本等写入 `flow.out`（或其它 `flow` 键）或 `ctx.out`。

节点 type **按入口种类拆开**（与入口对称）：

| type | 用于 | 立刻交付 |
|------|------|----------|
| `http-return` | 开放 HTTP 图 | 晋升后写出（`data.status` 默认 200，写在晋升之后、覆盖 `out.status`） |
| `subflow-return` | 子流图 | 晋升后挂父 `nodes.<子流节点id>.out` |
| （无） | 场景图 | **不提供**返回节点；自然走尽；多种分支用 IF |

运行时：

1. 读取必填 **`data.from`**（路径段，保存缺省写 `flow.out`），`resolve(from)` 须为 **Map**。  
2. `ctx.out.clear()` 后 `putAll` 晋升结果。  
3. **`http-return`**：再写入 `data.status`（缺省 **200**，须 100–599，**覆盖**晋升包里的 `status`）。  
4. **`subflow-return`**：无 `status` 配置项。  
5. 按节点 type **立刻交付**（须与当前 `entryKind` 匹配）；**不停**，继续往后走。整次 Run 第二次命中返回 → 异常。

| 配置项 | type | 说明 |
|--------|------|------|
| `from` | 两者 | **必填**；晋升来源，默认 `flow.out` |
| `status` | `http-return` | 可选；默认 200；晋升**之后**写入，覆盖 `out.status` |
| 顶层 `name` | 两者 | 节点壳必填；展示名，不进 `data` |

图校验（与 §2.2 一致）：开放/子流 **至多一次**返回节点；`subflow-return` 不得配 `status`；入口可达子图上的返回 type 须匹配；HTTP/子流 **须**配置 `fallbackOut`。场景禁止返回节点。

`http-return` 示意（注意顶层 `name` 与 `data.from` / `data.status`）：

```jsonc
{
  "id": "n-ret",
  "type": "http-return",
  "name": "支付成功回包",
  "position": { "x": 480, "y": 0 },
  "data": {
    "from": "flow.out",
    "status": 200
  }
}
```

`subflow-return` 示意：

```jsonc
{
  "id": "n-ret",
  "type": "subflow-return",
  "name": "返回父流",
  "position": { "x": 480, "y": 0 },
  "data": {
    "from": "flow.out"
  }
}
```

### 4.2 入参（形状 vs 值）

**原则：三种入口各管各的声明字段，不统一成一份 `fields` / 共用组件形态。**  
入参声明与测值分开（沿用各面既有字段 type 词表，如 `GraphInputField`；**不**再流级 `inputSpec`）：

| 入口 | 声明字段（无测值） | 值从哪来 | 不符时 |
|------|-------------------|----------|--------|
| **`http-entry`** | **`inputShape: { body, query, headers }`** | 入站请求 | **平台 400，不进图**（§3） |
| **`subflow-entry`** | **`inputDecl: [{ name, type?, required? }]`**（扁平） | 父 `subflow.inputs` 灌 `in` | 本轮仅提示；不对齐不硬拦开跑 |
| **`scenario-entry`** | 可选 **`inSeedKeys: [{ name, type?, required? }]`**（提示） | `scenarios[].inSeed` | 补空行 / UI 标 required；本轮不硬拦开跑 |

HTTP `inputShape` 怎么拆（**仅** HTTP）：

- **body**：字段树（可嵌套 `children`；父级 type 多为 object / json；必填、类型等）  
- **query / headers**：轻量**扁平**参数表（name / type / required / remark…），**无 children**、**不写测值**  
- 真实 query/header/body 按形状校验并注入 `in`

子流 / 场景**不**使用 `inputShape` 三节表，也**不**互相复用对方的 `inputDecl` / `inSeedKeys` 字段名。

出参仍**不**要求入口再声明响应字段树；HTTP/子流只需一份兜底（§4.3），不是字段树。  
环境字段落盘名统一为 **`envId`**（场景子集与 HTTP 入口共用此键；附录示意同此）。

**字段 `type`**：不新开一套枚举。各面沿用现有词表即可——入参契约侧现有 `GraphInputField`（string / number / boolean / json…）；若场景表单复用 Input 节点控件则跟 `InputFieldTypes`（text / number / boolean / select…）。缺省仍按各面现逻辑（多当字符串）。出参不强制带类型的字段树。

### 4.3 入口兜底出参（已拍板）

**定位**：安全网，不是第二种响应表。  
**一句话**：进了图，但整次 Run **一次 `return` 都没摸到** → 用入口上那份默认失败 `out` 交付；Run 仍失败。

| 规则 | 定法 |
|------|------|
| **谁要配** | **HTTP 入口、子流入口必配**一份；场景入口不要 |
| **有几份** | **恰好一份**（`data.fallbackOut` 或等价）；禁止多套失败模板 / 按错误码选型 |
| **形状（分治）** | **HTTP**：完整 `{ status, headers, body }`；**子流**：仅业务兜底对象（引擎收束规范成 `{ body: <该对象> }` 再挂父） |
| **何时交付** | 仅当整次 `return` 执行次数 = **0**；在**收束**交付（这是「收束默认不写」的**唯一例外**） |
| **命中过 return** | 收束**绝不**再写第二遍（不覆盖已交付内容） |
| **成败** | 用了兜底 → 对外/对父**有包**，本 Run / 父步仍记失败（未定稿 / 缺 return） |
| **和平台错包** | 没进图 → 平台错包；进了图才轮到兜底 |
| **和业务失败包** | 故意的 401 / 业务码仍应图内 `return`；兜底宜像「未执行到返回」，勿冒充业务码 |
| **造流提示** | 仍鼓励 IF 各业务臂画 `return`；某臂漏画 → 运行时走兜底（画布不额外提示），不改「至多一次 return」 |

创建 HTTP 入口时，平台可预填完整 out 模板（用户可改），示意：

```jsonc
{
  "status": 500,
  "headers": {
    "Content-Type": "application/json;charset=UTF-8"
  },
  "body": {
    "code": "NO_RETURN",
    "message": "未执行到返回节点"
  }
}
```

创建子流入口时，预填**业务对象**（无 status/headers），示意：

```jsonc
{
  "code": "NO_RETURN",
  "message": "未执行到返回节点"
}
```

`alwaysRun`：不另规定 `return` 强制始终执行。若失败后 `return` 被 bypass → 零次 return → 兜底交付，调用方/父流仍能收到包；**故意业务回包仍应画并走到 return**。

---

## 5. 三种一等入口

### 5.1 场景入口

- **场景列表挂在本入口上**（每入口一份子集：环境 + `inSeed` 值树）；入口之间可重复配同类场景，不设流级共用大表。  
- 可选 **`data.inSeedKeys`**（`[{ name, type?, required? }]`）：只提示场景该填哪些键；**无测值**；与 HTTP `inputShape` / 子流 `inputDecl` **分治**，字段名互不混用。场景配置按提示补空 `inSeed` 行、UI 标 `required`；本轮不硬拦开跑。  
- 开跑用所选场景的 **`scenarios[].inSeed`** 灌 `in`。  
- 不 HTTP 写出；成败看步骤 / 断言。  
- **不提供**返回节点（无 `scenario-return`；场景轨自然走尽）。混图可另有 `http-return` / `subflow-return` 给开放/子流轨用，与场景入口不冲突；**场景入口可达子图不得含返回节点**。
- **混图分轨返回（守卫写法）**：返回节点放在 `run.entryKind` 守卫的 IF 臂里（`run.entryKind eq <非 scenario>` 或 `ne scenario`），场景 Run 静态走不到该臂 → **允许**；没有这层守卫则按上一条报**画布异常**（开跑硬拦）。  
- **无** `fallbackOut`。  
- 可选入口说明。  
- **`data.maxSteps`（入口壳，可选）**：单次 Run 步数上限；新建默认约 200；缺省开跑补默认。场景条目不再挂失败策略 / maxSteps。  
- **节点失败**：固定记失败并走失败后继续（`alwaysRun`）；不设场景级 `onNodeFailure` / 策略 `prompt` 暂停。  
- **存档失败**：见环境上存档点插件 config 的 `onSnapshotFailure`（`abort` | `continue`），不挂场景。

### 5.2 子流入口

- **`data.inputDecl`**：扁平 `[{ name, type?, required? }]`，对齐父 `subflow.inputs` 的键清单；**不**用 HTTP 三节 `inputShape`。  
- **一份 `fallbackOut`**：**业务兜底对象**（无 status/headers）；引擎零次 return 收束时规范成 `{ body: <该对象> }` 再挂父。**不**声明回法表。
- **`data.maxSteps`**：同入口壳约定（缺省开跑补默认）。  
- 父节点 `inputs` 映射灌入后从该入口起步。  
- 图校验：整次 Run **至多一次** `return`（IF 各臂可各画一个；真并行域至多一臂带 return）；须有兜底。  
- 执行到 `return`：定稿并**立刻**把 `out` 整包挂到父 `nodes.<子流节点id>.out`（**只要执行到 return 就挂**，含失败后继续才摸到 return）。  
- **零次 return**：收束时把入口 `fallbackOut`（经上述包装）挂到父同位置；子 Run / 父步**仍失败**。  
- 子图曾业务失败 → 父步骤 / 子 Run **仍失败**（挂了 `out` 也不改成败）。  
- **失败后父流仍可读 `nodes.<id>.out`**（含错误码等）做后续断言 / Assign——**有内容 ≠ 成功**；读用不改变子步已记的失败。  
- 父侧在子流节点后断言失败：同理，挂载已发生，Run 可记失败。  
- 嵌套上限仍 **2** 层。  
- 本轮不做父 `inputs` ↔ `inputDecl` 的开跑硬拦（声明仅提示）。

### 5.3 HTTP 入口

- **有 HTTP 入口 = 已开放入站**。人跑 / 套件走**场景入口**，与开放入站无关。  
- method + path、环境、请求 format（入站解析用）。`path` 只写业务 path（如 `/v3/refund`），**不**写 `/open-http` 或 `projectId`。对外 URL 见 §5.3.2。  
- `path` **不得**占用平台保留前缀（§5.3.2）；保存或入站预检直接拦。  
- 入参 **`data.inputShape`**（**仅** HTTP）：`body` 字段树（可嵌套 `children`）+ 扁平 `query` / `headers`；运行时值来自**入站请求**（按形状注入 `in`）；**不符 → 400**。  
- **须**配置一份完整 **`fallbackOut`**（`status` / `headers` / `body`，§4.3）。  
- **`data.maxSteps`**：同入口壳约定（含协议 `{protocol}-entry`；插件不另发明限额字段）。  
- **不**在入口上做平台鉴权 / 自动 401；要鉴权是**图内业务**（判断 → 组 `out` 含 status 401 → return）。  
- **不**在入口上维护成功/失败响应表；**不**选手填响应 Content-Type（见 §4.0）。  
- **不**在入口上配置「开放入站名额 / 并发上限」（见 §6.2.1）。  
- 握连接：图合法且能开跑 → 跑图 → **命中 `return` 则立刻写出** → 图可继续断言 → 收束只收尾；**零次 return** → 收束用 `fallbackOut` 写出；不能开跑则平台错包（缺登记、图坏、槽满等——不是业务鉴权）。  
- 可选入口说明（给人看）。

```text
请求 → 能开跑？──否──► 平台错包（非业务 401）
         │是
         ▼
      跑图 → 有 return？──是──► 立刻写出定稿 out → 断言… → 收束（不再写）
                │否
                ▼
           收束：写出入口 fallbackOut；Run 记失败
```

### 5.3.1 HTTP 唯一键（已拍板：整套质衡全站唯一）

| 项 | 定法 |
|----|------|
| **键** | `method + path`（不含 host / query） |
| **作用域** | **整套质衡全站**唯一（含：同一张流上多个 HTTP 入口、同项目不同流、不同测试项目） |
| **冲突** | 允许同时存在；**保存不拦**，画布/列表标 error；**开跑与入站硬拦**，提示已占用方；不做后注册覆盖 / 静默抢路由 |
| **未登记** | 入站找不到键 → 平台错包 404（§3） |
| **规范化** | method 大写；path 补前导 /、折叠连续 /、剥 query/fragment、去尾 /（根保留 /），大小写敏感；存量可用 OpenHttpRouteIndex.findAmbiguousRouteKeys 只读预检 |
| **跨项目** | 全站同一键只允许一处占用。多项目同键按冲突处理，入站 404，不猜项目 |

### 5.3.2 对外 URL 与注册放行（已拍板：同端口）

目标：仿第三方时调用方只改 `baseUrl`，path 保持第三方原样。默认**不**新开入站端口。

| 项 | 定法 |
|----|------|
| **听哪里** | 与管理 API 同一后端端口（本地一般为 `8800`）。不要打页面端口 `5180`：开发时 Vite 只代理 `/dev-api`，Compose 里 nginx 只把 `/prod-api/` 转到后端 |
| **path** | 等于图内 `http-entry.path`，例如 `POST http://127.0.0.1:8800/v3/refund` |
| **放行** | 保存图后，把该入口的 `method + path` 写入开放路由索引。请求打到后端时，**只有命中已登记路由才匿名**；未命中仍走管理面登录门禁 |
| **登记权威** | 仍是已保存 `graph_json` 里的 `http-entry`；索引只是缓存，不另建路由表 |
| **禁止 catch-all** | 不得把「没匹配到 Controller 的 path」一律当入站 |
| **禁止平台前缀** | 对外 URL **不**使用 `/open-http/{projectId}`；`projectId` 不进 path |

**平台保留 path（禁止登记成开放路由）**

`http-entry.path` 不得占用管理面已有前缀，至少包括：`/login`、`/register`、`/captchaImage`、`/logout`、`/project`、`/api/project`、`/system`、`/monitor`、`/dashboard`、`/ai`、`/common`、`/test`、`/profile`、`/open-http`，以及 Swagger / Druid 文档口。避免仿第三方把管理接口匿名掉。

**拿掉 `projectId` 之后如何找到项目**

`method + path` 在**整套质衡全站**唯一（§5.3.1）。全站定位：

- 全站只有一处占用该键：直接进该项目
- 未登记，或存量脏数据导致多处占用：平台 404，不猜项目

**未登记 path 的对外表现**

未命中开放路由时，请求仍按管理 API 处理，未登录就是 401。这和真第三方常见的 404 不同，是共端口的代价。仿第三方只保证**已登记**的 method+path；不要把该端口上任意 401/404 都理解成入站结果。已命中入站匹配后，键冲突仍按 §5.3.1 回平台 404。

---

## 6. 运行时分轨

### 6.1 子流

1. 开跑前图须合法（至多一次 return；须有 `fallbackOut`；并行域 / IF 规则见 §2.2）。  
2. 执行到 `return` → 父 `nodes.<子流节点id>.out` = 晋升后的定稿包；**不**摊进父 `flow`。  
3. 可含真并行：无 return 的臂照常跑；全部臂结束后再收束；已挂载则收束不再挂。  
4. 零次 return → 收束挂 `fallbackOut`；子/父仍失败。  
5. 成败：有业务失败则父步失败；与是否已挂 `out` 无关（见 §6.4）。  
6. 父流在子步失败后仍可读已挂的 `out`；不影响成败口径。

### 6.2 开放 HTTP

0. 对外 URL 与匿名范围见 §5.3.2。  
1. 开跑前图须合法（同上）。  
2. 不能开跑 → 平台错包。  
3. 入参形状不符 → **400**，不进图。  
4. Input 暂停 → 503。  
5. 执行到 `return` → **立刻写出**定稿 `out`；图/并行其它臂可继续；全部结束后收束不再写。  
6. 零次 return → 收束写出 `fallbackOut`；Run 记失败。  
7. return 后断言失败：响应**已发出**；Run 记失败。  
8. **入站名额何时腾（已拍板）**：响应一交付（return 或兜底写出）即腾位；后置断言不占对外容量。见 §6.2.1。  
9. **调用方断开（已拍板）**：图**照常跑完**写报告。收完响应就关连接是常态；若断了就停，return 后断言会形同虚设。

### 6.2.1 开放入站名额（已拍板：不进 HTTP 入口）

**名额** = 平台同时能接待的开放入站请求数（占满 → 平台错包 503「槽满」）。  
与现有「人跑 / CI **环境跑流槽**」不是同一件事：环境槽管测流占环境；这里只管开放 HTTP 握连接入站。

| 定法 | 说明 |
|------|------|
| **HTTP 入口上不配** | 入口只谈契约（method/path/形状/兜底/说明）；不填「本入口并发」 |
| **首版** | 平台（或后续项目级）写死一个合理总上限即可；满则 503 |
| **腾位时机** | 响应交付后立即腾（§6.2-8）；不跟整图跑完绑死 |
| **以后若可配** | 落在**平台 / 项目运维**设置，不塞进每个 HTTP 入口（避免多入口数字叠在一起说不清） |

### 6.3 场景

自然结束即可；**不画**返回节点。  
无 `fallbackOut`。可含隐式扇出。

### 6.4 `alwaysRun`（失败后继续）——一种口径，不拆模式

业务用途：前面挂了，后面标了始终执行的步还想跑（常见：一串子流一次看全）。**不对用户再拆「场景/HTTP/子流三种 alwaysRun 模式」。**

统一规则：

1. 首错后进入失败后继续；未标 `alwaysRun` 的步可 bypass；标了的照跑。  
2. **执行到 `return` 就按 entryKind 交付**（HTTP 写出 / 子流挂载 / 场景快照）——**含**失败后继续才走到的 return。  
3. 整次 Run 仍 **至多一次 return**（与 §2.2 相同）；失败后继续也不得撞第二个 return。  
4. **成败与交付分离**：只要发生过业务失败，Run / 父步仍记失败；不因已经写出/挂载而改成成功。  
5. 收束：能自然结束（扇出各臂跑完）就收束写 Run；开放/子流若整次从未 return → 用 **`fallbackOut` 交付一次**，并按「缺 return」记失败。  
6. **不**规定 `return` 默认 `alwaysRun`：被 bypass 时靠兜底保证调用方/父流有包；故意业务回包仍应走到 `return`。

造流（含 AI）：业务分支仍应画 return；平台不提供多套开关让用户选「失败后挂不挂」。

---

## 7. 与插件的边界

| 平台 | 插件 |
|------|------|
| 三种入口、返回、收束、入参形状、出参 `out`、HTTP/子流兜底出参、可选入口说明 | 协议入口 + codec + 该 kind 的交付登记（return / 零次兜底） |
| 平台错包内置 | 运维类能力等 |
| Run / AI / MCP 壳 | 各面贡献（§7.1）；**与 2.0.0 同发，不另版** |

### 7.1 插件兼容面（摘要）

画布节点/属性；Run 步骤与详情（从哪个入口进、如何收束、`out` 摘要）；报告；Staging；MCP；套件/CI 错误码；模板；审计。  
改画布默认仍 **Staging → 确认 → 保存**（Web AI 助手半自动路径）。完整度级别同前（能启用 / 能画能跑 / 能看懂 / AI 可用 / 官方完整包）。

### 7.2 MCP / AI 读写面（已拍板）

**一切按 2.0 新模型；不兼容、不双写旧字段。**

| 做 | 不做 |
|----|------|
| 读写**入口节点**（入参形状、HTTP method/path、入口说明 `doc`、HTTP/子流 `fallbackOut`、场景入口上的场景子集/`inSeed`） | 流级大一统 meta 入参；多套入口失败模板 |
| 读写**返回节点**（`from` / `http-return` 的 `status`）；跑流语境看 **`out`** / `nodes.<子流节点id>.out` | 流级大一统出参表 |
| `submit_*` / 读图工具字段与画布契约对齐 | 与已实现节点壳不一致的字段名 |

**Staging 例外（产品已落地）**：MCP **默认只读**。成员角色有 `mcp:flow:write` 后，`create_flow` / `submit_*` / upsert 等工具**成功即写库**，不经 Web Staging 确认；与 §7.1 默认路径并存，细则见 [mcp.md](./mcp.md)。Web 端 AI 助手仍走 Staging。

---

## 9. 分期建议（同发列车内的实现批次）

原则：

- **同一 2.0.0 发布**；批只是开工顺序，不是「流先上、插件后上」，也**不**拆成 2.0.1 半截发版。  
- 插件消费面与流画布**并行推进**，tag 前须都能演示。  
- **批 1 拆两轨**：契约主链（1a）先可演示；真并行（1b）可并行开工，但不得拖死 1a。  
- 各批「验收」用人话核对；细则见正文对应节，不另开批号。

| 批 | 做 | 说明 |
|----|----|------|
| 0 | 定案、开 `feat/flow-2.0`；插件契约/官方插件仓对齐发布列车；Flyway 2.0 基线方向对齐 | — |
| **1a** | **契约主链（引擎）**：`from` 晋升 `out`；`http-return` / `subflow-return` 立刻写出/挂载；至多一次；零次收束用 `fallbackOut`；交付后腾入站名额；断开后图仍跑完；子流失败仍可读 `out` | **先可演示**；不含真并行 |
| **1b** | **隐式扇出（引擎）**：非 condition 多出边各臂都走；至多一臂 return；一臂失败其它臂照跑 | 可与 1a **并行**；合入前 1a 验收须绿 |
| 2 | 三种入口上画布（HTTP/子流含 fallbackOut、envId）；人跑在场景入口属性；注入 entryKind + entryNodeId + trigger；全站 method+path 开跑硬拦（保存放行） | 与插件 UI/登记面可并行 |
| 3 | 入参形状/场景值树；形状不符 → 开放 400；每入口可选说明；详情以说明为主；MCP 读写面同步 2.0 | — |
| 4 | **官方插件**可装可跑样本（本轮以存档点为准）；协议入口/`{protocol}-entry` 消费面**后置**（type 识别已有，codec/交付登记另开） | 与流同发列车仍有效；协议演示不挡存档点验收 |
| 5 | 抛光、种子/模板按 2.0 重写、tag **v2.0.0** | 一流+插件一口切 |

### 9.1 各批验收（人话）

**批 0**

- 分支与插件仓已挂上同一发布列车；对外口径不再写「插件不承诺版本」。

**批 1a（主链）**

- 开放：跑到 `return` 立刻回包；后面断言挂了不改已回的包；Run 可记失败。  
- 开放/子流：零次 `return` → 收束用入口 `fallbackOut`；Run 仍失败。  
- 子流：`return`（或兜底）后父可读 `nodes.<id>.out`；有内容不改成败。  
- 响应交付后腾入站名额；调用方断开后步骤仍跑完。  
- 子流定稿只挂 `nodes.<id>.out`；父流用占位符 / Assign / 断言读取。

**批 1b（真并行）**

- 可画普通节点多出边两臂；一臂 return、一臂旁路。  
- 两臂都带 return → **挂图异常**（可保存、画布标异常、开跑硬拦）。  
- 一臂业务失败 → 另一臂跑完，Run 可失败。

**批 2**

- 空白新建流；可拖场景 / HTTP / 子流入口；HTTP/子流能编 `fallbackOut`。  
- 人跑 = 点**场景入口** → 右栏选场景 → ▶；`run.entryKind` / `entryNodeId` / `trigger` 可注入。  
- 全站重复 method+path → 保存放行、列表标 error、开跑硬拦。
- 画布以多出边表达扇出（接 1b）。

**批 3**

- HTTP 入参形状不符 → 400 不进图。  
- 场景挂在入口上（`envId` + `inSeed`）；详情以入口说明为主。  
- MCP/AI 只走 2.0 字段，不双写旧 meta。

**批 4**

- 至少一个官方插件可装可跑：**库存档点**（`qualitest.sut-db-archive-point`）按插件仓 README「最短上手」——被测机装 `sdap` + bind → 质衡 zip/发现目录登记 → 项目挂载 `bindAlias` → 环境开总闸并启用 → 顶栏徽章 → 节点 `snapshotBefore` 跑流触发存档。  
- **协议入口消费面后置**：本轮不验收 `{protocol}-entry` 真入站/回包；引擎仅保留 type 识别。交付扩展 SPI / SSE 另开，不塞进本批。

**批 5**

- 种子/模板按 2.0 重写；文档与行为一致；打 **v2.0.0**。

---

## 10. 明确不做

- 必选的成功/失败响应表（响应目录）作为运行时契约；入口上**多套**失败模板 / 按码选型（只允一份 `fallbackOut`）  
- 从流自动抽出完整接口文档当唯一真相  
- OpenAPI（或同类）导出；对接靠入口说明 / MCP 读图即可  
- 画布上的结束类节点  
- 把返回做成默认结束  
- 「最后一次 return 为准」；并行两臂都 return；同序双 return  
- 把「IF 各臂到尽头」当成非法（那是常态）；也不因某臂漏 return 就硬拦保存（画布不提示 + 运行兜底即可）  
- HTTP 入口再挂「是否开放」开关；入口级平台鉴权 / 自动 401（鉴权只做图内业务）  
- HTTP 入口上配置开放入站名额 / 每入口并发上限（名额属平台或项目运维，见 §6.2.1）  
- 全站重复的 `method + path` 后注册覆盖（冲突保存放行、开跑硬拦，见 §5.3.1）  
- 开放入站默认新开独立端口；8800 上 catch-all 匿名；插件说明书自报 `anonymousPaths` / `permitAll`；给每个协议加 `/open-tcp/**` 这类平台前缀（见 §5.3.2）  
- 把 Host 写进 HTTP 唯一键（唯一键仍是全站 `method + path`）  
- 返回节点上灌整份 body / headers（应用 Assign 打包 `flow.out`）  
- 裸 `return` / `scenario-return`；成功/失败两套返回 type（多种回法靠 IF）  
- 规定返回节点默认 `alwaysRun`（零次靠入口兜底保证有包）  
- 2.0 另立一套入参 type 词表（沿用各面现有即可）  
- 非入口当第二套开始点  
- 一上来完整 JSON Schema / XSD  
- 子流失败还合并进父流（除非单独立项）  
- 图 JSON / 库表热迁移旧格式  

---

## 11. 讨论纪要

- 回法 = **出参 `out`**；返回按 `data.from` 晋升并按 entryKind 立刻写出/挂载；收束默认只收尾。  
- **返回节点配置**：必填 `from`；`http-return` 可选 `status`（默认 200，覆盖晋升包里的 `status`）；顶层 `name` 必填；`data` 仅 `from`（及 HTTP 的 `status`）。  
- **不要**硬要响应表：开放 HTTP「return 反啥写啥」；子流也不在入口声明回法清单。  
- **入口兜底出参（已拍板）**：HTTP/子流入口各一份 `fallbackOut`；仅整次零次 return 时在**收束**交付；命中过 return 则收束不再写；用了兜底 Run 仍失败；不是多套失败模板；故意业务包仍走 return。见 §4.3。  
- **子流合并（已拍板）**：`return` 时整包挂父 `nodes.<子流节点id>.out`；零次则挂 `fallbackOut`；父侧读子定稿用 `nodes.<id>.out` / Assign。失败后父仍可读 `out`，有内容不改成败。  
- **return 图约束（已拍板）**：整次 Run——开放/子流**至多一次**（零次走兜底）；场景**不画**返回节点；混图可有 `http-return` / `subflow-return`（场景入口可达子图不得含返回，除非返回节点在 `run.entryKind` 守卫的 IF 臂里）。**IF 互斥臂可各有 return**（漏臂不提示、走兜底，不硬拦）；**真并行域静态禁止多臂都带 return**；同序双 return 非法。非法拓扑 / 残缺配置：**可保存 + 画布异常 + 开跑硬拦**（路由占用冲突也保存放行，但开跑硬拦）。  
- **隐式扇出（已拍板）**：普通节点多出边各臂都走；一臂失败其它臂仍跑完；至多一臂 return；`flow` 同键勿并发写。见 §2.2.2。  
- **立刻写出（已拍板）**：`return` 时按 entryKind 写出/挂载，图继续；已交付则收束不再二次写出；其后断言失败不撤回已写出内容。  
- **开放入站名额 / 断连（已拍板）**：交付后腾位；断开后图仍跑完；**名额不进 HTTP 入口**（首版平台写死总上限，以后若可配也只到平台/项目级）。见 §6.2.1、§14.3。  
- **已消化（审阅）**：§14.1–14.8（形状不符→400；`envId` 统一）。  
- 给人看的说明 = **每入口可选自由文档**，不从流里抽表。  
- 入口节点化；人跑在场景入口属性；多入口 + entryKind。  
- 返回默认可继续；路径走尽（含扇出各臂）才收束。  
- **HTTP 唯一键（已拍板）**：`method + path`；**整套质衡全站不许同时可跑**（同流/跨流/跨项目冲突：保存放行、开跑硬拦，不覆盖）。见 §5.3.1。  
- **开放入站对外面（已拍板）**：同端口注册放行；对外 path 保持第三方原样；保留平台 path 黑名单。见 §5.3.2。  
- **入参形状 vs 值（已拍板）**：入口上 body 树 + query/header 表均为**无值声明**；场景单独**值树**（`inSeed`）；对齐现有 fields / inSeed 分工。  
- **响应 Content-Type（已拍板）**：`out.headers` 优先，否则 `application/json;charset=UTF-8`；入口不选手填。  
- **HTTP 入口（已拍板）**：存在即开放，无 `open` 开关；**无**入口级鉴权/自动 401，鉴权只做图内业务；入参形状不符 → 平台 400 不进图。  
- **环境字段（已拍板）**：场景子集与 HTTP 入口统一 **`envId`**。  
- **HTTP status（已拍板）**：可在打包对象或 `scope=out` 写入；`http-return` 的 `data.status` 在晋升后覆盖；未配时节点默认 200。  
- **字段 type（已拍板）**：不另立枚举；沿用各面现有类型（`GraphInputField` / Input 节点等）。  
- **入口说明（已拍板）**：挂入口节点；多套靠切换看；分享深链只前期考虑、本次不做。  
- **多场景入口（已拍板）**：每入口自带场景子集，不流级共用大列表。  
- **新建流（已拍板）**：完全空白，不预置入口；用户自己拖。  
- **OpenAPI（已拍板：不做）**：用不到；发对接材料复制入口说明，或 MCP/AI 读图。  
- **MCP（已拍板）**：只暴露 2.0 入口/返回（`from`/`status`）/`out`/兜底与节点壳 `name` 等。  
- **alwaysRun（已拍板）**：一种口径——执行到 return 就交付；不强制 return 的 alwaysRun；零次靠兜底；成败与交付分离；不拆多模式。  
- **最小图示例（已补）**：见 §13（场景-only、HTTP+return+兜底）。  
- **`run.trigger`（已拍板）**：首版就要；与 entryKind 正交；收束仍只看 entryKind。枚举见 §2.1.0。  
- **数据与种子（已拍板）**：Flyway 2.0 基线；种子/模板与本文契约对齐。  
- **发布切口（已拍板）**：**2.0.0 = 流契约 + 插件同发大更新**；`platform-plugins.md` 与插件消费面对齐；批内可并行，tag 前一流一插件一起上。

---

## 12. 相关文档

- [test-flow-nodes.md](./test-flow-nodes.md)  
- [flow-variables-and-values.md](./flow-variables-and-values.md)  
- [mcp.md](./mcp.md)  
- [ai-staging.md](./ai-staging.md)  
- [platform-plugins.md](./platform-plugins.md)  

---

## 13. 附录：最小合法图 JSON 示意

> 示意用，字段名以落地实现为准。节点壳见 §2.5（顶层 **`name` 必填**，`data` 仅存该 type 业务配置）。  
> 仅两条：场景（可不 return）、HTTP（宜 return 立刻写出；须带 `fallbackOut`）。

### 13.1 场景-only（人跑 / 套件）

`scenario-entry` → HTTP 业务一步 → 尽头。无 return 合法。

```jsonc
{
  "nodes": [
    {
      "id": "e-sc",
      "type": "scenario-entry",
      "name": "默认场景入口",
      "position": { "x": 0, "y": 0 },
      "data": {
        "doc": "",
        "maxSteps": 200,
        "scenarios": [
          {
            "id": "sc1",
            "name": "冒烟",
            "envId": "<envId>",
            "inSeed": {}
          }
        ]
      }
    },
    {
      "id": "n-http",
      "type": "http",
      "name": "调用被测接口",
      "position": { "x": 240, "y": 0 },
      "data": {
        "apiId": "<apiId>"
      }
    }
  ],
  "edges": [
    { "id": "ed1", "source": "e-sc", "target": "n-http" }
  ],
  "meta": {}
}
```

开跑：`entryKind=scenario`，`entryNodeId=e-sc`，`trigger` 如 `ui`/`suite`/`mcp`；选场景 `sc1` 灌 `inSeed`；`maxSteps` 取自入口；存档失败策略取自环境存档点插件；走到 `n-http` 无后继 → 收束写 Run。

### 13.2 HTTP 开放（宜 return；须兜底）

`http-entry`（含 `fallbackOut`）→ Assign 写入 `flow.out` → `http-return`（`from` 晋升 + 立刻写出）→ 可选断言 → 尽头。  
若整次未碰到 return → 收束写出 `fallbackOut`。

```jsonc
{
  "nodes": [
    {
      "id": "e-http",
      "type": "http-entry",
      "name": "退款入站",
      "position": { "x": 0, "y": 0 },
      "data": {
        "method": "POST",
        "path": "/v3/refund",
        "envId": "<envId>",
        "maxSteps": 200,
        "doc": "开放退款入站说明（可选）",
        "inputShape": {
          "body": [
            { "name": "orderId", "type": "string", "required": true }
          ],
          "query": [],
          "headers": []
        },
        "fallbackOut": {
          "status": 500,
          "headers": {
            "Content-Type": "application/json;charset=UTF-8"
          },
          "body": {
            "code": "NO_RETURN",
            "message": "未执行到返回节点"
          }
        }
      }
    },
    {
      "id": "n-assign",
      "type": "assign",
      "name": "组出参",
      "position": { "x": 240, "y": 0 },
      "data": {
        "assignments": [
          {
            "scope": "flow",
            "name": "out",
            "op": "set",
            "value": {
              "headers": {
                "Content-Type": "application/json;charset=UTF-8"
              },
              "body": { "ok": true }
            }
          }
        ]
      }
    },
    {
      "id": "n-ret",
      "type": "http-return",
      "name": "成功回包",
      "position": { "x": 480, "y": 0 },
      "data": {
        "from": "flow.out",
        "status": 200
      }
    },
    {
      "id": "n-assert",
      "type": "assert",
      "name": "回包后校验（可选）",
      "position": { "x": 720, "y": 0 },
      "data": {
        "rules": []
      }
    }
  ],
  "edges": [
    { "id": "ed1", "source": "e-http", "target": "n-assign" },
    { "id": "ed2", "source": "n-assign", "target": "n-ret" },
    { "id": "ed3", "source": "n-ret", "target": "n-assert" }
  ],
  "meta": {}
}
```

开跑（入站）：`entryKind=http`，`entryNodeId=e-http`，`trigger=http`；请求注入 `in` → Assign 写 `flow.out` → **http-return**（`from` 晋升 + `status` 覆盖 + 立刻写出）→ assert → 收束（不再写）。若零次返回节点 → 收束写出 `fallbackOut`，Run 失败。

---

## 14. 待拍板（业务口径 · 审阅纪要）

> 核心主线已收束；§14.1–14.8 审阅项全部消化。  
> 写的是「谁在什么时候拿到什么结果」，不是引擎实现细节。  
> 开工顺序见 **§9**（批 1 已拆 1a 主链 / 1b 真并行）。

### 14.1 失败了还要不要回包？✅ 已拍板

**定法**：不强制 `return` 的 `alwaysRun`。开放 / 子流入口挂一份 `fallbackOut`；整次零次 return 时收束交付，调用方/父流**有包**，Run 仍失败。故意业务失败包（401 等）仍应图内 `return`，勿靠兜底冒充。见 §4.3、§6.4。

### 14.2 「分支里有的回、有的不回」算不算合法图？✅ 已拍板

**定法**：开放 / 子流 **至多一次** return；某 IF 臂漏画 → 画布不提示、不硬拦保存；运行时走该臂则零次 return → **入口兜底**。业务臂仍鼓励各画 return。场景**不画**返回节点（无对外兜底）；非法拓扑可保存、画布标异常、开跑硬拦。

### 14.3 回完包之后图还在跑？✅ 已拍板（偏能用，不省资源砍正确性）

**已经定了的**：

开放入站可以先 `return` 把响应发给调用方，**图后面还能继续跑**（比如再断言）。

```text
调用方发请求
    → 跑图 … → return：响应已经发出去了
    → 后面还在跑断言 / 其它步
    → 整张图跑完 → 收束，写 Run 报告
```

- 调用方手里那份包 = **return 当时**的内容  
- 后面断言挂了 → **只影响质衡里这次 Run 成败**，**不会**改已发出的包  

**运维两问定法**（符合正常开放调用习惯；不为省资源把「先回包再断言」废掉）：

1. **名额何时腾**：响应一交付（`return` 或 `fallbackOut` 写出）就腾位；后置断言不占对外容量。  
2. **名额配在哪**：**不进 HTTP 入口**。首版平台写死总上限（满 → 503）；以后若可配也只到平台/项目运维，见 §6.2.1。  
3. **调用方断开**：后面步骤**照常跑完**写报告。收完响应就关连接是常态；若「一断就停」，return 后断言形同虚设。写出前断开同理：图仍跑；交付时连接已无按写出失败记，不砍整段报告。

### 14.4 「真并行」首版要不要上？✅ 已拍板：能（要做）

**定法**：2.0 用**普通节点多出边**做隐式扇出（无 `fork`/`join` 节点）。一臂业务失败 → 其它臂照常跑完，Run 可记失败。细节见 §2.2.2。

### 14.5 子流失败了，父流还能不能用它的出参？✅ 已拍板：能用，不影响成败

**定法**：能用。子流只要执行到 `return`（或零次时的兜底），父侧就有 `nodes.<id>.out`，**失败后也可以读**（例如拿错误码再断言）。  
**不影响**：有 `out` **不会**把子步/Run 洗成成功；成败仍看步骤结果。和「交付与成败分离」一致。见 §5.2、§6.1。  
（暂停续跑、嵌套两层挂两次——偏边界，不挡主线。）

### 14.6 同一个 path，谁能对外提供？✅ 已拍板：整套质衡全站不许并存

**定法**：`method + path` 在**整套质衡全站**唯一；同流多入口、同项目不同流、不同项目之间都不允许重复。冲突 → **保存放行、开跑硬拦**，不做覆盖。未登记 → 404。见 §5.3.1。

### 14.7 「流 2.0 + 官方插件一口切」对外两套话？✅ 已拍板：大版本一起上

**定法（A）**：产品 **2.0.0** = 流契约 + 平台插件**同发**一口切；tag 前官方插件可装可跑样本须能演示（本轮以**存档点**为准）。  
`platform-plugins.md` 已改状态：跟 2.0 同发，**去掉**「不承诺版本」。协议入口等消费面仍属同列车口径，**实现后置**（见 §9 批 4）。

### 14.8 文案小伤？✅ 已拍板

1. **入参形状不符** → **平台 400**，不进图（§3、§4.2、§6.2）。  
2. **环境字段**统一为 **`envId`**（场景子集与 HTTP 入口；附录已改）。

### 14.9 审阅收束清单

1. ~~开放 / 子流 return 与失败回包~~ → **已拍板**：`fallbackOut`（§4.3）。  
2. ~~槽位 / 断连 / 名额不进入口~~ → **已拍板**（§14.3、§6.2.1）。  
3. ~~真并行首版~~ → **已拍板：要做**（§14.4、§2.2.2）。  
4. ~~子流失败后父能否用 out~~ → **已拍板：能用，不改成败**（§14.5）。  
5. ~~method+path 唯一~~ → **已拍板：整套质衡全站不许重复，冲突硬拦**（§14.6、§5.3.1）。  
6. ~~插件同发~~ → **已拍板：大版本一起上**（§14.7）。  
7. ~~文案小伤~~ → **已拍板**：形状→400；`envId` 统一（§14.8）。

§14 审阅项已全部收束。