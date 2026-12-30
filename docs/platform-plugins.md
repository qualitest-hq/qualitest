# 质衡平台插件

> **状态**：与产品 **2.0.0** 同发（见 [flow-contract-2.0.md](./flow-contract-2.0.md)）。运行靠说明书 `runtime.cli`；通道由平台推断。  
> **协议入站口子（契约已留、实现后置）**：插件可声明 `ingress`，由宿主登记监听；禁止自报匿名路径。见 §2.9。HTTP 开放入站仍是核心，不走插件。

> **实现**：已落地——zip/本机目录登记、环境启用、项目挂载、破坏性总闸、CLI + `local-exec` / `exec-agent`、Prepare/Finalize、存档点 Checkpoint、环境徽章/横幅/调色板与模板占位。官方包**不**内嵌主仓 jar。检查表见 **§10.8**。  
> **完备性缺口与拟增口子**：见 [plugin-system-gaps.md](./plugin-system-gaps.md)。  
> **不含**：JetBrains Helper、Cursor MCP（接入通道 ≠ 平台插件）。  
> **已定结论**：§9 · **实现对照**：§10 · **扩展哲学**：§7。  
> **各插件数据结构 JSONC**：写在对应插件仓 `docs/design.md`（说明书与挂载 / config / args / `--config` 等）。

## 三分钟看懂

1. **插件是什么**：说明书（`qualitest.plugin.jsonc`）+ 可选被测旁 CLI（`cli/`）+ 可选界面贡献（`ui`）。凡须被测配合的事（存档、拨钟、造数、代跑命令…）都做成插件，不写进质衡核心。
2. **启用 ≠ 调用**：环境里启用只是「允许用」；真正动被测要等 **Invoke**（跑流挂点、图节点、按钮）。
3. **能力是插件私有的**：`archive.restore` 只属于各自 `pluginId`；调用时必须写 `invoke(pluginId, capability, …)`，**无**全局能力名录。
4. **核心只搭架子**：挂点、Invoker、总闸、审计、界面槽、`pluginAction`。被测细节在插件与被测 CLI。

**怎么读**：§1 边界 → §2 说明书（必读）→ §3 能力与界面 → §4 隔离与安全 → **§10** 实现契约。

### 规范用语

| 用语 | 含义 |
| --- | --- |
| **必须** | 违反则拒启用、图校验失败或跑流失败（原因码见 §4.2 / §10） |
| **禁止** | 实现不得提供该路径 |
| **默认** | 未另声明时的唯一行为 |
| **后置** | 本期不做；不占作者主表字段 |

§1～§8 与 §10 冲突时，**以 §10 为准**。

---

## 1. 边界：核心 vs 插件

> **人话**：需要被测「特殊配合」→ 插件；所有项目都要且与引擎语义强绑定的 → 核心。

插件能干活时，界面**必须**能表达（顶栏、徽章、贡献节点），否则契约不完整：官方运行包**必须**至少有一种 B 类可见贡献（§3.2）。

### 判定口诀

| 问 | 是 → | 否 → |
| --- | --- | --- |
| 改被测数据 / 时钟 / 旁路状态？ | 插件 · 运行端 | 下一问 |
| 改测流编辑/运行呈现（随插件装卸）？ | 插件 · 界面端 | 下一问 |
| 强绑某一被测 / 云厂商细节？ | 插件 | 下一问 |
| 所有项目都要，且与引擎语义强耦合？ | **核心** | 插件或项目配置 |

| 归核心 | 归插件 |
| --- | --- |
| 项目/环境/权限；节点执行语义；画布/报告壳；`pluginAction`；挂点**何时**触发 | 须被测配合的**执行**（存档点 CLI、拨钟、造数…）；UI 贡献；被测旁 CLI |
| 出站 HTTP、串行调度、质衡存储；开放 HTTP 入站与匿名登记 | 执行通道推断（`local-exec` / `exec-agent`）；协议入口 `{protocol}-entry` 的 codec 与交付（宿主开监听） |

**核心只给架子**：`Invoker.invoke(pluginId, capability, …)`、总闸、互斥槽、审计、UI 槽。  
**禁止**在核心内置「怎么 dump 被测库」「怎么拨钟」等被测细节。

### 铁律

| 判断 | 结论 |
| --- | --- |
| 须专用 CLI / 本机脚本 / bind 文件才能干成？ | **必须**插件；核心**不**直调被测端点 |
| `capabilities[]` | **本包私有**；**禁止**全局开放名录 |
| 核心开放什么 | 宿主挂点名、`Invoker`、总闸、`uiSlots`——**不是** `archive.create` 等业务名 |

未启用却配置了依赖某能力的意图 → 失败，**禁止**核心兜底。

### 开放原则：默认拒绝，具名开放

- 运行端 / 界面端**必须**只走 Invoker、UiRegistry。
- **调用链**：挂点 / `pluginAction` / 工具条 → `invoke(pluginId, capability, …)` → 有 `runtime.cli` 则经执行通道起 CLI。**禁止**插件反向访问质衡未开放 API。
- 界面贡献写在 `ui`；**禁止**写进 `capabilities[]`。
- **第三方插件视为不可信**：**禁止** JAR 热装进质衡 JVM；插件**禁止**改质衡 Java 主仓。  
- **禁止**说明书自报 URL 前缀、`permitAll`、`anonymousPaths`、Filter、Servlet；入站由宿主登记（§2.9）。
- **互斥**：同环境启用时，仅 `uiSlots` 同槽名碰撞才拒启用。
- **插件间禁止依赖**：说明书**禁止** `requires`、`projectMount.inheritFrom`；需要同类挂载时各写各的 `projectMount`。出现旧键 → `MANIFEST_INVALID`。

### 启用 vs Invoke（必读）

```text
说明书入库（zip / 发现目录）
        │
        ▼
【启用】环境勾选、填 config、保存 → §10.3
        │  成功后登记进启用集，ui 进 UiRegistry
        │  通常尚未动被测
        ▼
【Invoke】invoke(pluginId, capability, …) → §10.4
        │  可多次：Prepare、节点、按钮
        ▼
被测被改或读到结果；失败 → 原因码
```

| | **启用** | **Invoke** |
| --- | --- | --- |
| **触发** | 人在环境配置 | 跑流 / 图 / 工具条 |
| **主要检查** | 说明书、`hostVersion`、`uiSlots`、本包挂载、config、总闸、通道插件 ping… | 已启用、`hostVersion`、能力 gate、CLI ping、执行结果 |
| **总闸** | 包内任一 `gate: destructive` 则启用须开破坏性闸 | 该能力再查一次 |

例子：存档点 `archive.restore` 带 `gate: destructive`——环境开破坏性闸并启用插件后，`onCheckpoint` 可 `archive.create`；关闸后 **restore** Invoke → `GATE_DENIED`。

**停用**：摘 UI 与绑定；图上 `pluginAction` **即时**标失效（不落盘）。

**卸包**（`POST /project/pluginHost/uninstall`，体含 `pluginId`、可选 `uninstallCliEnvIds`）：

1. 对勾选且执行代理可达的环境，经代理 `POST /uninstall` 删被测侧业务二进制（失败记入 `cliUninstallFailed`，**不回滚**质衡侧）。
2. 扫测试流图：删除该 `pluginId` 的 `pluginAction` 节点及相连边；若本包声明 `onCheckpoint` 且卸后无其它仍启用的存档挂点包，则清除 http/script/assign 上的 `snapshotBefore`。
3. 软删该插件的项目挂载与环境绑定；软删登记；删除**插件目录**下该包文件夹（插件目录是唯一来源，重启发现不会让已卸载的包复活）。
4. **不**清理项目模板中的 `templatePluginMounts`（模板是共享种子包；编辑页可标「包未登记」）。**也不**改写模板 `templateFlows` 内可能残留的 `pluginAction`。

候选环境见 `GET /project/pluginHost/uninstall-candidates?pluginId=`（仍有未软删绑定的环境）。不建 CLI 安装账；未勾选 / 代理不通 / 未绑定的机器卸后不再追，需自行跑 `uninstall.sh`。

停用 vs 卸包、模板 Apply「包未登记仍写挂载」、另存带插件步骤等关联面与缺口：见 [plugin-system-gaps.md §3](./plugin-system-gaps.md)。

### 刻意不做

- 为每个插件新增引擎节点类型（统一 `pluginAction`）
- 公网任意 JAR 热装；用插件绕过未开放能力  
- 插件自报匿名 HTTP 路径或改宿主安全链
- 改质衡自身 DB / 时钟
- 被测旁默认常驻守护（默认短生命周期 CLI）

### 命名风格

| 类别 | 规则 | 示例 |
| --- | --- | --- |
| `gate` / 槽名 | kebab-case 或点分段 | `destructive`、`flow.badge.db-archive-point` |
| 能力名 | `^[a-z][a-z0-9.-]*$` | `archive.create` |
| 插件 id | 同上，建议 `qualitest.*` | `qualitest.sut-db-archive-point` |
| 调色板步骤 id | `^[a-z][a-z0-9-]*$`，**禁止** `/` | `clock-advance` |

---

## 2. 一个插件长什么样（必读）

### 2.1 一份说明书，最多三端

说明书：`qualitest.plugin.jsonc`（JSONC）。

| 形态 | 规则 |
| --- | --- |
| zip 包 | 根目录**必须**含说明书与 `SHA256SUMS`；可选 `cli/`、`ui/`、`assets/`。装包与发现只对照包内清单核对完整性，不另找外部哈希 |
| 本机插件目录 | `qualitest.plugin.discovery-dirs` **只取第一项**（默认 `plugins`）：上传解压、启动扫描、卸载删除都在这一个目录 |

官方包：**一插件一仓**；主仓不塞 classpath 虚包。

| 端 | 装到哪 | 包内 | 用户感知 |
| --- | --- | --- | --- |
| 界面端 | 质衡 Web | `ui` + 可选 `ui/` | 顶栏、徽章、调色板 |
| 运行端 | 质衡 app | `runtime`、`hooks` | 何时 invoke 谁 |
| 被测 CLI | 被测机 | **`cli/`** | 存档、拨钟等 |

硬约束：

- 说明书 `id` 与被测侧绑定约定一致。
- 有运行能力时**必须**声明 **SUT 侧 CLI**：`runtime.cli`（`bin`、`pingArgs`、可选 `argMap`）。
- 环境策略进环境 **`config`**（`configSchema`）；**禁止**写死进流程图。
- **项目挂载** `projectMount`：键存在项目上，启用只读注入（§2.5.1）。
- 连接/密钥默认在被测 **bind 文件**；质衡表单原则上不收密码。

### 2.2 目录样例（CLI 插件）

```text
qualitest.sut-db-archive-point-1.0.0.zip
├─ qualitest.plugin.jsonc
├─ cli/
│   ├─ install.sh / uninstall.sh
│   ├─ sdap
│   └─ install.md
├─ ui/
└─ SHA256SUMS
```

### 2.3 说明书字段

| 字段 | 必填 | 规则 |
| --- | --- | --- |
| `pluginId` / `pluginVersion` / `displayName` | 必须 | 身份；`pluginVersion` semver（与 CLI ping 的 `version` 比对）。环境页插件卡片显示包版本，可点「检查 CLI 版本」对照被测端 ping 回报的版本；不一致时按通道提示推送安装、同机安装脚本或人工升级 |
| `hostVersion` | 必须 | 插件声明认哪些宿主契约代际；对象 `{min, max?}`（见下） |
| `remarks` | 可选 | 仅展示 |
| `capabilities` | 必须（可 `[]`） | 本包私有能力；**禁止** `ui.*` |
| `uiSlots` | 默认 `[]` | 裸槽名，如 `flow.badge.db-archive-point`（§4.1） |
| `hooks` | 默认 `[]` | `invoke[]` ⊆ 本包能力名 |
| `configSchema` | 可选 | 环境 `config` JSON Schema |
| `argsSchema` | 可选 | 节点/工具参数（palette 项可自带） |
| `projectMount` | 可选 | §2.5.1 |
| `push` | 可选 | `products[]`：`productId`（省略则用 `runtime.cli.bin`）、`artifact` / `artifactWin` |
| `providesExecChannel` | 可选 | `true` → 本包可作 `exec-agent` 通道提供者 |
| `ui` | 可选 | §3.2 |
| `ai` | 可选 | `ai.tools[]` 造流助手 / MCP Function Tool |
| `runtime` | 有能力时须含 `cli` | §2.3.1 |
| `ingress` | 可选 | 协议入站意图；宿主登记，见 §2.9。实现后置 |

总闸只看能力上的 **`gate`**（本期仅 **`destructive`**；省略 = 无额外闸）。

#### `hostVersion`（插件声明 · 宿主判定）

插件写死自己认哪些宿主契约代际；质衡公布 `PluginHostVersion.CURRENT`（正整数代际，**不是**产品 semver），装包/发现/启用时做不等式：

```text
min ≤ CURRENT 且（未声明 max 或 CURRENT ≤ max）
```

不通过 → `HOST_VERSION_MISMATCH`。宿主**不**维护 `MIN_SUPPORTED` 放行窗口。

| 写法 | 含义 |
| --- | --- |
| `{ "min": 1 }` | 认一切 ≥ 1 的宿主代际（无上界；官方包首期用此） |
| `{ "min": 1, "max": 1 }` | 只认代际 1 |
| `{ "min": 1, "max": 2 }` | 闭区间 |

与三线分离：`pluginVersion`（包 semver）≠ `hostVersion`（契约代际）≠ 产品 `qualitest.version`。

**旧包 / 宿主升级（运行期无效）**

| 状态 | 行为 |
| --- | --- |
| 未安装的本地 zip | **不管**；装包时再验 |
| 装包 / 发现 | 缺 `SHA256SUMS` 或文件与包内清单不一致 → `PACKAGE_CHECKSUM_INVALID` |
| 装包 / 发现 / 启用 | 不兼容 → `HOST_VERSION_MISMATCH` |
| 库内已启用但声明范围不接纳新 `CURRENT` | **不**自动把 `enabled` 置 0（配置保留）；视为**运行期无效**：显式 Invoke → `HOST_VERSION_MISMATCH`；挂点收集跳过；`providesExecChannel` 不参与通道推断 |
| 恢复 | 安装声明覆盖新 `CURRENT` 的包后，再启用或继续用原绑定 |

环境插件列表：`hostCompatible=false` 时标「宿主不兼容」，隐藏能力按钮；启用失败带 `HOST_VERSION_MISMATCH` 提示。

#### `capabilities[]`

```jsonc
{
  "name": "archive.restore",
  "effect": "write",           // read | write
  "gate": "destructive",       // 可选；仅 destructive
  "auditTemplate": "还原存档 {{args.saveId}}"  // 可选；只允许 {{args.x}} / {{stdout.x}} / {{config.x}}
}
```

| `gate` | 启用 | Invoke |
| --- | --- | --- |
| 省略 | 无额外闸 | 无额外闸 |
| `destructive` | 环境破坏性总闸须开（`allowDestructiveReset=1`） | 再查一次 |

启用：本包所有 `destructive` 能力并集 → 须开闸。Invoke：只查本次能力。

#### `projectMount`

本包自声明字段与 inject；**禁止** `inheritFrom` 或其它插件 id 引用。

```jsonc
"projectMount": {
  "fields": [ { "name": "bindAlias", "required": true, "pattern": "^[a-z][a-z0-9-]{1,63}$" } ],
  "inject": [ { "from": "bindAlias", "to": "db.bindAlias" } ]
}
```

#### `runtime.cli`

```jsonc
"runtime": {
  "cli": {
    "bin": "sdap",
    "pingArgs": ["ping"],
    "argMap": { "saveId": "--id", "storeKey": "--db" }
  }
}
```

| 字段 | 规则 |
| --- | --- |
| `bin` | **必填**；PATH 上的命令名 |
| `pingArgs` | 默认 `["ping"]`；启用/Invoke 前探活 |
| `argMap` | Invoke `args` 键 → CLI 开关 |

### 2.3.1 运行形态推断

> **人话**：有运行能力的插件须声明 `runtime.cli`；Invoke 经执行通道起被测旁短生命周期 CLI。

| 条件 | 行为 |
| --- | --- |
| `capabilities` 非空 | 须有合法 `runtime.cli.bin` |
| 执行 | 平台推断 `local-exec` 或 `exec-agent`（§2.3.2、[专文](./platform-ops-exec-channel.md)） |

CLI 要求：`cli/install.sh`、`uninstall.sh` 可装可卸；Invoke 合并环境 config + 项目挂载 + 平台注入写临时配置再调 CLI。

### 2.3.2 执行通道（平台推断）

| 层 | 含义 |
| --- | --- |
| **载荷** | `runtime.cli.bin` 在被测机上的业务命令 |
| **通道** | 本机 `local-exec`，或已启用 `providesExecChannel` + `baseUrl` 的 `exec-agent` |

细节见 [platform-ops-exec-channel.md](./platform-ops-exec-channel.md)。

### 2.3.3 官方插件索引

各仓 **`docs/design.md` 为该插件权威契约**；本文只做索引。

| 包 | 专文 | 要点 |
| --- | --- | --- |
| `qualitest.sut-db-archive-point` | [design.md](https://github.com/qualitest-hq/qualitest-plugin-sut-db-archive-point/blob/main/docs/design.md) | CLI `sdap` / `archive.*` |
| `qualitest.sut-db-scenario-seed` | [design.md](https://github.com/qualitest-hq/qualitest-plugin-sut-db-scenario-seed/blob/main/docs/design.md) | CLI `sdss` / `seed.*` |
| `qualitest.sut-sys-clock-dial` | [design.md](https://github.com/qualitest-hq/qualitest-plugin-sut-sys-clock-dial/blob/main/docs/design.md) | CLI `qt-sut-sys-clock-dial` / `clock.*` |
| `qualitest.sut-exec-agent` | [design.md](https://github.com/qualitest-hq/qualitest-plugin-sut-exec-agent/blob/main/docs/design.md) | 分机代跑；`providesExecChannel` |
| `qualitest.sut-net-chaos` | [design.md](https://github.com/qualitest-hq/qualitest-plugin-sut-net-chaos/blob/main/docs/design.md) | 后置示意 |

```jsonc
// 存档点骨架（细节见专文）
{
  "pluginId": "qualitest.sut-db-archive-point",
  "pluginVersion": "1.0.0",
  "hostVersion": { "min": 1 },
  "displayName": "被测库存档点",
  "capabilities": [
    { "name": "list", "effect": "read" },
    { "name": "archive.create", "effect": "write" },
    { "name": "archive.restore", "effect": "write", "gate": "destructive" },
    { "name": "archive.delete", "effect": "write" }
  ],
  "uiSlots": ["flow.badge.db-archive-point"],
  "hooks": [
    { "name": "onCheckpoint", "order": 50, "invoke": ["archive.create"] }
  ],
  "runtime": {
    "cli": { "bin": "sdap", "pingArgs": ["ping"] }
  }
}
```

```jsonc
// 拨钟（CLI 已落地；完整说明书以插件仓为准）
{
  "pluginId": "qualitest.sut-sys-clock-dial",
  "pluginVersion": "0.1.0",
  "hostVersion": { "min": 1 },
  "displayName": "被测系统拨钟",
  "capabilities": [
    { "name": "clock.read", "effect": "read" },
    { "name": "clock.set", "effect": "write", "gate": "destructive" },
    { "name": "clock.advance", "effect": "write", "gate": "destructive" },
    { "name": "clock.reset", "effect": "write", "gate": "destructive" }
  ],
  "uiSlots": ["flow.banner.clock"],
  "hooks": [
    { "name": "onRunPrepare", "order": 80, "invoke": ["clock.set"] },
    { "name": "onRunFinalize", "order": 20, "invoke": ["clock.reset"] }
  ],
  "runtime": {
    "cli": {
      "bin": "qt-sut-sys-clock-dial",
      "pingArgs": ["ping"],
      "argMap": { "at": "--at", "by": "--by" }
    }
  }
}
```

### 2.4 画布：`pluginAction`

**禁止**为每插件新增 `FlowNodeType`。统一 `pluginAction` + `ui.palette.nodes`。

`pluginAction` 是**引擎落点类型**（图存盘 / 卡片 / Invoker），**不是**节点库可添加的内置类型。节点库里插件步骤的**唯一来源**是当前环境已启用包的 `ui.palette.nodes`；拖入时预填 `pluginId` / `paletteNodeId` / `capability`。没有声明 palette 的包不会在节点库出现对应步骤（通道型如执行代理靠徽章即可）。

`ui.palette.nodes[]` 至少：`id`、`label`、`capability`；`capability` **必须**属于本包 `capabilities`，否则该步骤被忽略。`argsSchema` 可选。

图节点：

```jsonc
{
  "type": "pluginAction",
  "pluginId": "qualitest.sut-sys-clock-dial",
  "paletteNodeId": "clock-advance",
  "capability": "clock.advance",
  "config": { "by": "P2D" }
}
```

- 一颗步骤**只按** `pluginId + paletteNodeId` 定位调色板步骤（前端可用性键 `pluginId::paletteNodeId`）；`capability` 仅作展示，运行时由后端从步骤取，**不按** `capability` 回退匹配。缺 `paletteNodeId` 或步骤不存在：画布灰显、保存报错、跑流失败。
- 可用态按**当前环境**启用集**即时**计算；未启用 → 失效标；跑流 **`NODE_CAPABILITY_UNAVAILABLE`**。卡片与属性面板共用同一判定；投影未拉到时保持中性，不提示失效。**禁止**把瞬时失效落图保存。
- **无参数步骤**：步骤未声明可用 `argsSchema`（既无 `type` 也无非空 `properties`）时，属性面板只显示「此步骤无需参数」，不提供手填 JSON；保存不校验 `config`，运行时不传参数。前后端判定规则一致。
- 属性面板从已启用调色板步骤中选择能力（带 `argsSchema` 表单），改选时清空 `config`；**禁止**把空壳「插件步骤」当作节点库入口。
- 插件 `ai.tools[]`：启用后进造流助手 / MCP；调用经 Invoker，**不改图**。

### 2.5 环境组合

```jsonc
{
  "envId": 12,
  "plugins": [
    {
      "id": "qualitest.sut-db-archive-point",
      "version": "1.0.0",
      "enabled": true,
      "config": { "db": { "resolve": "bind-file", "bindEnvKey": "staging" } }
    }
  ]
}
```

Prepare/Finalize 按 `hooks.order` 调度。**禁止**环境 `prepareOrder`。

### 2.5.1 项目级挂载

Web 入口：**项目详情 → 插件挂载**（`/project/testProject/plugins/:testProjectId`）；说明书 `projectMount` 声明字段与 `inject`（**禁止**继承其它插件）；缺必填 → `PROJECT_MOUNT_REQUIRED`。环境**禁止**覆盖只读注入键。各插件挂载行按本包 `pluginId` 独立存放。包 zip 登记在侧栏 **平台配置 → 插件管理**（宿主级共享，非按项目各装一份）。

### 2.6 包 JSON vs 平台落库

| | 包契约 JSON | 平台 SQL |
| --- | --- | --- |
| 谁写 | 插件作者 | 安装、环境配置、跑流 |
| 典型内容 | capabilities / hooks / ui / runtime | 包登记、环境绑定、总闸、审计 |

| 实体 | 语义 |
| --- | --- |
| **包登记** | `plugin_id`、`version`、manifest 快照 |
| **环境插件绑定** | `env_id`、`plugin_id`、`enabled`、`config` |
| **环境总闸** | 破坏性闸（`gate.destructive` ↔ `allowDestructiveReset`） |

**禁止落库**：节点插件失效态（即时算）；`remarks` 单独成表。

### 2.7 分发与信任

| 端 | 安装 |
| --- | --- |
| 质衡侧 | zip → `POST /project/pluginHost/install`；卸包 → `POST /project/pluginHost/uninstall`（可勾选环境卸被测 CLI）；插件目录 `qualitest.plugin.discovery-dirs`（只取第一项，环境变量 `QUALITEST_PLUGIN_DIR`）支持相对/绝对路径，默认相对工作目录下的 `plugins`；Web：侧栏 **平台配置 → 插件管理** |
| 被测 CLI | 推送安装 / `cli/install.sh`；卸包对话框勾选经代理卸，或被测机自行 `uninstall.sh` |

- 装包与启动/手动发现：**必须**用包根 `SHA256SUMS`（GNU `sha256sum` 文本：64 位十六进制、两空格、相对路径）核对除清单自身外的全部常规文件。缺清单、漏列、多文件、摘要不符 → `PACKAGE_CHECKSUM_INVALID`，不登记。只验包内自洽，**不**拉外部哈希，也**不**用登记表 `contentHash` 代替本门。签名 / 发布者信任后置。
- Web **不写**被测盘；有 `exec-agent` 时可编排 `sut-push` 装 CLI / 写 bind。
- MCP / 本机 Agent：配质衡侧 + 返回安装说明；**不**假装远程改盘。

### 2.8 Web 入口与权限

| 层级 | 入口 | 说明 |
| --- | --- | --- |
| 宿主包登记 | 侧栏 **平台配置 → 插件管理**（`/platformConfig/pluginHost`） | 全站装包 / 卸包 / 发现 / 兼容；总管入口 |
| 插件审计 | 侧栏 **平台配置 → 插件审计** | 写操作与 Invoke 的人话列表；权限复用 `project:testPluginPackage:list` |
| 项目挂载 | 项目详情 → **插件挂载** | 仅本项目 |
| 环境启用 | 环境管理 → **平台插件** | 启用 / config / Invoke / sut-push |

制品下载 `GET /project/pluginHost/artifact/{token}` 凭短时 token，给执行代理拉文件；这是管理面上的能力 URL，**不**并进开放 HTTP 路由表，也**不**由插件声明匿名。

**平台菜单权限**（`sys_menu`：C 菜单「插件管理」+ 其子 F 按钮；与 `@PreAuthorize` 对齐）：

| perms | 用途 |
| --- | --- |
| `project:testPluginPackage:list` | 包列表 / UI 目录 |
| `project:testPluginPackage:edit` | 上传 zip / 卸包 / 发现 |
| `project:testPluginProjectMount:query` | 读挂载 |
| `project:testPluginProjectMount:edit` | 写挂载 |
| `project:testPluginEnvBinding:list` | 环境绑定与 UI 投影 |
| `project:testPluginEnvBinding:edit` | 启用 / 停用 / Invoke / sut-push |

**项目成员权限**（`TestProjectMemberPerm`）：

| code | 用途 |
| --- | --- |
| `plugin:mount:view` | 读本项目挂载 |
| `plugin:mount:edit` | 保存本项目挂载 |
| `env:view` / `env:edit` | 环境插件列表 / 启用与 Invoke（沿用环境权） |

### 2.9 协议入站（契约已留、实现后置）

HTTP 开放入站是**核心**能力，不由插件贡献。对外面见 [flow-contract-2.0.md §5.3.2](./flow-contract-2.0.md)：后端同端口、按已保存 `http-entry` 的 `method + path` 注册放行。

协议入口 `{protocol}-entry` 由**宿主**登记监听，插件只声明意图。说明书可选：

```jsonc
{
  "ingress": {
    "protocol": "tcp",     // 对应图节点 tcp-entry；须匹配 {protocol}-entry 短名规则
    "listen": "port"       // http | port
  }
}
```

| 字段 | 规则 |
| --- | --- |
| `ingress.protocol` | 小写协议短名；图节点 type 为 `{protocol}-entry` |
| `ingress.listen` | `http`：挂到后端同端口的开放路由登记（仅当该协议本身走 HTTP）。`port`：非 HTTP 协议，由宿主按环境/项目配置分配监听端口 |

宿主职责：开监听、匿名范围、把入站交给对应入口与 codec。插件**禁止**：

- 自报 URL 前缀、`permitAll`、`anonymousPaths`、Filter、Servlet
- 把入站挂到 `/project/**` 或 `/api/project/**`
- 用插件回调改管理面匿名白名单

非 HTTP 协议不能靠 path 注册放行，仍由宿主开监听端口。这与「HTTP 入站不必新开默认端口」并行，互不替代。

编解码仍走插件 CLI / 后续 host worker，**禁止**进 JVM。真入站、codec、该 kind 的交付登记仍后置；引擎目前只识别 `{protocol}-entry` type。新增本字段若在实现时构成破坏性契约变更，再升 `PluginHostVersion.CURRENT`。

---

## 3. 能力归属与宿主挂点

质衡**不**维护开放业务能力名录。调度只认：

| 挂点枚举 | 用途 |
| --- | --- |
| `onRunPrepare` | 跑前 |
| `onRunFinalize` | 跑后 |
| `onCheckpoint` | 快照前后 |
| `onFlowInspect` | 流检查 invoke |
| `onAwaitInput` | 等人输入 |

`Invoker.invoke(pluginId, name, …)`；**禁止** `invoke("archive.create")` 全局按名路由。

#### 平台 Invoke 信封（`PluginInvokeRequest`）

能力 `args` 与 CLI `--config` 以各插件 `docs/design.md` 为准；平台侧入参信封如下：

```jsonc
{
  "projectId": 1,                       // 可空；由调用方用环境所属项目补齐
  "envId": 1,                           // 必填
  "runId": 99,                          // 可选；写入 CLI 临时配置
  "pluginId": "qualitest.sut-db-archive-point",
  "capability": "archive.create",       // 须属该包 capabilities
  "args": { "saveId": "cp-1" },         // 能力参数
  "source": "pluginAction",             // 审计：挂点名 / pluginAction / pluginHost…
  "hookName": null,                     // 挂点调度时非 null（如 onRunPrepare）
  "runOutcome": null                    // 仅 onRunFinalize：success | failed | aborted
}
```

### 3.1 官方示例（非名录）

| 包 | 私有能力（示例） | 被测旁 |
| --- | --- | --- |
| `qualitest.sut-db-archive-point` | `archive.*` | CLI `sdap` |
| `qualitest.sut-db-scenario-seed` | `seed.*` | CLI `sdss` |
| `qualitest.sut-sys-clock-dial` | `clock.*` | CLI `qt-sut-sys-clock-dial` |
| `qualitest.sut-exec-agent` | `agent.*` | 代理进程 + `providesExecChannel` |
| `qualitest.sut-net-chaos` | `net.*` | CLI（后置） |

### 3.2 界面贡献

写在 `ui`；启用进 UiRegistry。**禁止**在 `capabilities` 声明界面假能力。

| 模式 | 写哪里 | P0 |
| --- | --- | --- |
| 徽章/横幅/环境页 | `ui.chrome` / `ui.env` | 官方包至少一种可见 |
| 调色板 | `ui.palette.nodes` | 契约 P0 |
| 流检查 | `ui.inspections` | 可选 |

`ui.env`：壳由平台渲染 `configSchema` / `projectMount`（JSON Schema → `@lljj/vue3-form-element`）；可选 `panel.entry` ESM。

`ui.inspections`：`evaluator` 为 `platform.*` 或 `invoke`（仅 run 阶段经 `onFlowInspect`）。

若 `ui.chrome.banner` 存在且未写 `uiSlots`，启用时平台**自动**补 `flow.banner.{banner.id}` 槽（与手写 `uiSlots` 二选一习惯即可）。

---

## 4. 隔离、生命周期、安全

### 4.1 `uiSlots`

同环境另一 `pluginId` 已占相同槽 → `UI_SLOT_MUTEX`。`providesExecChannel` **不**参与槽互斥。

### 4.2 跑流挂点与原因码

```text
启动 → onRunPrepare → 跑图（→ onCheckpoint）→ onRunFinalize → 终态
```

阶段内：收集各插件对应 hook 的 `invoke[]`，按 `hooks.order` → `pluginId` 依次 invoke。默认失败策略 **`fail_run`**（P0 skip 白名单 = ∅）。

| 原因码 | 含义 |
| --- | --- |
| `MANIFEST_INVALID` | 说明书不合法 |
| `PACKAGE_CHECKSUM_INVALID` | 缺 `SHA256SUMS` 或包内文件与清单不一致 |
| `HOST_VERSION_MISMATCH` | 插件 `hostVersion` 与宿主 `CURRENT` 不兼容 |
| `PROJECT_MOUNT_REQUIRED` | 缺项目挂载 |
| `UNKNOWN_CAPABILITY` | 能力不属于该 pluginId |
| `UI_SLOT_MUTEX` | uiSlots 冲突 |
| `GATE_DENIED` | 破坏性总闸未开 |
| `CLI_UNREACHABLE` | CLI / 执行代理 ping 失败 |
| `CONFIG_SCHEMA_INVALID` | 环境 config 不符 |
| `HOOK_ACTION_NOT_OWNED` | hook invoke ∉ 本包能力 |
| `PROVIDER_NOT_FOUND` | 未启用 |
| `NODE_CAPABILITY_UNAVAILABLE` | 图节点不可用 |
| `INVOKE_FAILED` | CLI / 代理执行失败 |
| `HOST_API_DENIED` | 未开放 Host API |

### 4.3 安全

1. 只动配置的被测/代理；**禁止**改质衡系统时间/库。
2. 破坏性 Invoke **必须**审计；其它 Invoke 与生命周期写操作同样落插件审计表（见下）。
3. 密钥进环境 config，**禁止**进流程图。
4. 第三方包不可信；**禁止** JAR 进质衡进程。

#### 插件审计（给人看）

专用表 `test_plugin_audit`，只追加。查询：侧栏 **平台配置 → 插件审计**。

| 记 | 不记 |
| --- | --- |
| Invoke（挂点 / 图步骤 / 环境页 / 横幅 / AI / MCP），含失败；跑流内带 `runId` | 点跑、暂停、HTTP/断言等非插件步骤；整次 Run 时间线仍看跑流详情 |
| 装包、发现、卸包、启用、停用、保存挂载、推送安装、推送 bind | 列表、ping、打开页面、环境页 CLI 版本检查等只读 |

列表主句生成顺序：CLI 可选 `audit.summary` → 说明书 `auditTemplate` 填空 → 平台默认句。禁止插件 JS/JAR 转换器。stdout/stderr 由系统截取脱敏；能解析则详情展示「CLI 回包」。插件不能往审计表插行，也不能改壳上的成败与操作者。写库失败不阻断业务。

---

## 5. 与现有机制

| 现有 | 方向 |
| --- | --- |
| `snapshotBefore` | 执行 → 存档点插件 |
| `allowDestructiveReset` | **1:1** → `gate.destructive` |
| 拨钟 / 存档 | 插件 + CLI |
| 节点 | 核心类型 + **`pluginAction`** |

---

## 6. 共存规则

- 不同插件能力名正交可并存。
- `uiSlots` 启用互斥。
- 无全局能力唯一提供者。
- 同环境 `effect: write` 的 invoke 由平台串行化（内部锁，说明书无需声明）。

---

## 7. 非目标与扩展哲学

### 7.1 非目标

公网热装商店；无限 `FlowNodeType`；维护开放能力名录；改质衡服务器时钟；DSH 式无特权内核；第三方 JAR 热装进质衡 JVM；插件间 `requires` / `inheritFrom`；插件任意 SQL / 任意质衡写 API；平台级「通用被测查数 ORM」；插件自报匿名路径或改宿主安全链。

### 7.2 沟通模型（为何是子进程）

| 模型 | 沟通 | 质衡用法 |
| --- | --- | --- |
| 同进程 JAR（IDEA / Jenkins） | 方法调用、可传宿主对象 | **不用**于第三方；深改内核走主仓模块 |
| HTTP 常驻代理 | 网络请求 | `exec-agent`：质衡与被测**分机** |
| 子进程 `local-exec` | argv / 临时 `--config` / stdout / exit | **默认**：质衡本机起短命 CLI |

「本机」相对质衡 JVM；同机靶场走 `local-exec`，分机再启用执行代理。通道由平台推断，说明书**无**「强制某通道」字段（细节见 [platform-ops-exec-channel.md](./platform-ops-exec-channel.md)）。

与 IDEA 对齐的是**开口子哲学**（具名、默认拒绝、槽互斥、口子版本化），**不是**同进程 Extension Point。「插件长在宿主上」vs「宿主雇佣外包进程」——方向不同，勿学歪。

### 7.3 出站集成（Jira / 企微等）

- **不要**往被测装 CLI，**不要**经 exec-agent 推到靶场。  
- 推荐：说明书 + **质衡侧**短命 worker；Invoke 仍可 `local-exec`（起质衡机上的二进制）。  
- 契约拟增：`runtime.placement: host | sut`（见 [plugin-system-gaps.md](./plugin-system-gaps.md)），避免误推被测。  
- 跑后通知优先挂 `onRunFinalize`（看 `runOutcome`），或平台 Webhook——不为每个 IM 单开挂点。

### 7.4 为何继续禁止 JAR 热装

JAR 真能放大的是「改写质衡自己的深度」（引擎热路径、鉴权 Filter、换存储 SPI），不是存档/拨钟/出站。当前主线（第三方不可信 + 被测面 + CLI）下，缺能力优先**加扩展点 / Host placement**，不是先上热装。「不开口子、让插件翻内部类」会把私有实现逼成未声明公共 API，比好好设计口子更贵。

### 7.5 口子不够时怎么办

1. 收进契约（新挂点 / UI 槽 / Host 投影 / 报告槽等）→ 必要时升 `hostVersion`。  
2. 真深改内核且官方自用 → **主仓模块**，不是第三方热装。  
3. 私有化强定制 → 定制分支 / 官方交付，勿用「翻内脏」冒充插件生态。  
4. 受控逃逸：只读投影、Webhook、质衡侧 worker（仍优于翻 Bean）。  

有些需求根本不是插件（换整套存储/鉴权 = 产品能力）。拟增排队与优先级见 [plugin-system-gaps.md](./plugin-system-gaps.md)。

---

## 8. 相关链接

- [flow-contract-2.0.md](./flow-contract-2.0.md)
- [platform-ops-exec-channel.md](./platform-ops-exec-channel.md)（`local-exec` / `exec-agent`）
- [plugin-system-gaps.md](./plugin-system-gaps.md)（完备性缺口与拟增口子）
- 各官方仓 `docs/design.md`
- 运维金库（非本插件）：`qualitest-demo-host` `data/golden`

---

## 9. 已定结论（追溯）

| 条 | 结论 |
| --- | --- |
| A1 | invoke **必须**带 `pluginId`；hooks `invoke[]` 归属本包 |
| A2 | 无环境 `prepareOrder`；阶段内 `hooks.order` |
| A3 | 契约字符串 **kebab-case**；`uiSlots` **裸槽名** |
| B1 | 启用互斥仅 `uiSlots` |
| B4 | `gate` 在能力对象上；仅 `destructive` |
| B6 | capabilities 私有；UI 在 `ui` |
| B9 | 默认 `fail_run` |
| B10 | `runtime.cli`；包目录 **`cli/`** |
| C2 | 官方包外置 zip；**不**内嵌主仓 jar |
| C3 | 引擎类型 **`pluginAction`** |
| C6 | 被测特殊面 → 插件 + CLI |
| C7 | 通道推断；执行代理 = 官方插件 |
| C11 | 载荷 = 业务 CLI；通道见专文 |

细则以 **§10** 为准。

---

## 10. 实现契约

### 10.1 不变量

1. 能力私有于 `pluginId`。
2. `capabilities` ∩ UI = ∅。
3. Invoker / UiRegistry 唯一入口。
4. P0 挂点失败 → `fail_run`。
5. 有 `runtime.cli` 的官方路径；**禁止**核心直调被测 snapshot HTTP。
6. 第三方不可信；**禁止**插件写质衡 Java / 热装 JAR。
7. 入站由宿主登记；**禁止**插件自报匿名路径或改安全链。

### 10.2 说明书字段约束（摘要）

| 字段 | 约束 |
| --- | --- |
| `pluginId` / `pluginVersion` | 必填；旧键 `id`/`version` 不认 |
| `hostVersion` | 必填；`{min,max?}`；装包/启用时对 `CURRENT` 做范围校验 |
| `requires` / `projectMount.inheritFrom` | **禁止**；出现 → `MANIFEST_INVALID` |
| `uiSlots[]` | 裸槽名字符串 |
| `hooks[].name` | 五枚举挂点 |
| `hooks[].invoke` | ⊆ 本包 `capabilities[].name` |
| `runtime.cli` | 有能力时 `bin` 必填 |
| `providesExecChannel` | 可选布尔 |
| `push.products[].productId` | 省略 → `runtime.cli.bin` |
| `ingress` | 可选；`protocol` + `listen`（`http` \| `port`）；实现后置，见 §2.9 |
| `anonymousPaths` / `permitAll` | **禁止**；入站实现落地时出现 → `MANIFEST_INVALID` |

### 10.3 启用校验算法

对将启用插件 P、环境 E、项目 Proj：

1. **Parse** → `MANIFEST_INVALID`（含拒收 `requires` / `inheritFrom`）。
2. **hostVersion** → `min ≤ CURRENT ≤ max?`，否则 `HOST_VERSION_MISMATCH`。
3. **Project mount**（本包 `pluginId`）→ `PROJECT_MOUNT_REQUIRED`；只读键注入 config 视图。
4. **configSchema** → `CONFIG_SCHEMA_INVALID`。
5. **runtime.cli**：有能力列表时 `bin` 合法。
6. **Gate**：任一带 `destructive` → 环境破坏性闸须开 → 否则 `GATE_DENIED`。
7. **uiSlots**：互斥 → `UI_SLOT_MUTEX`；banner 自动补槽（§3.2）。
8. **Hooks**：`invoke` 归属 → 否则 `HOOK_ACTION_NOT_OWNED`。
9. **providesExecChannel**：须 `baseUrl` 且 `ping` 成功；同一环境只允许一个可用的执行通道插件，已有则拒启用（`CONFIG_SCHEMA_INVALID`，提示先停用）。
10. **Commit**：写绑定；UiRegistry。

### 10.4 Invoker

```text
invoke(envId, pluginId, capability, args, source) → Result | Error(code)
```

1. 已启用 → 否则 `PROVIDER_NOT_FOUND`。
2. **hostVersion** → `min ≤ CURRENT ≤ max?`，否则 `HOST_VERSION_MISMATCH`（已启用亦不放行）。
3. 能力存在 → 否则 `UNKNOWN_CAPABILITY`。
4. 能力 `gate` → `GATE_DENIED`。
5. `runtime.cli`：`ping` → `CLI_UNREACHABLE`。
6. 解析通道 → `local-exec` 或 `exec-agent` → 起 CLI → 失败 `INVOKE_FAILED`。
7. 写审计（成功与全部失败路径都落 `test_plugin_audit`；写库失败不阻断）。
8. 同环境 `effect: write` 串行（实现内锁）。

**「可用」唯一口径**（`PluginEnableService.listActive` / `requireActive`）：绑定未软删且 `enabled=1`、包已登记未软删、说明书可解析、`hostVersion` 兼容。挂点调度、通道推断、Invoke、AI 工具目录、流检查、环境 UI 投影都只认这一口径；不可用的绑定 **跳过**（不改 `enabled`）。

调用时绑定 `config` 须为合法 JSON，项目挂载缺失 / 损坏 / 不合格一律失败（`CONFIG_SCHEMA_INVALID` / `PROJECT_MOUNT_REQUIRED`），**不**静默沿用旧配置。

跑流错误码映射（`PluginFlowErrorMapper`）：`CLI_UNREACHABLE` / `INVOKE_FAILED` 为执行失败（插件步骤 `TF_PLUGIN_ACTION_FAILED`，快照 `TF_SNAPSHOT_FAILED`）；其余原因码为不可用（`TF_NODE_CAPABILITY_UNAVAILABLE` / `TF_SNAPSHOT_PLUGIN_UNAVAILABLE`）。

超时（`qualitest.plugin.*`）：`exec-timeout-ms`（默认 120000）能力调用；`ping-timeout-ms`（默认 30000）CLI 探活；`agent-install-timeout-ms`（默认 360000）经代理推送安装；`agent-admin-timeout-ms`（默认 60000）经代理写 bind / 卸载等管理操作。HTTP 侧在此基础上留余量。

Prepare/Finalize：**§4.2** 排序。

### 10.5 Host/Context 白名单（概要）

允许：`envId`、`runId`、`projectId`、`pluginId`、`capability`、`args`、`envConfig`、`projectMount`、受控 `audit`。

**禁止**：Spring 容器、任意质衡 Mapper、未登记出站 HTTP、任意 FS（CLI 通道除外）。

### 10.6 UI 登记

启用遍历 `ui`；`palette` 校验 capability ∈ 本包。模板绑定仅已启用插件只读投影。

### 10.7 P0 不做

公开插件商店；核心直调被测 snapshot；默认常驻被测守护；改质衡自身时钟/库；协议真入站与 codec；插件自报匿名路径。

### 10.8 实现检查表

**后端**

- [x] JSONC 解析 + §10.2
- [x] §10.3 启用序（关键路径）
- [x] 包登记 + 环境绑定
- [x] 装包 / 发现强制校验包内 `SHA256SUMS`
- [x] 卸包（清图上插件步骤 / 条件清 snapshotBefore + 软删挂载与绑定 + 勾选卸被测 CLI + 删插件目录中的包）
- [x] Invoker + `runtime.cli` + 通道推断
- [x] `gate.destructive`
- [x] 已启用包 hostVersion 运行期再验（Invoke / 挂点跳过 / 通道跳过）
- [x] Prepare/Finalize 全挂点调度
- [x] Host/Context 边界测试
- [x] 插件审计落库 + 人话列表（Invoke 与生命周期写操作）
- [ ] 协议入站 `ingress` 宿主登记（契约 §2.9；真入站 / codec 仍后置）

**前端**

- [x] 环境启用 + 项目挂载
- [x] 宿主包登记面板装包 / 卸包
- [x] 徽章 / `pluginAction`
- [x] 模板不可用占位加强
- [x] 环境插件列表「hostVersion 不兼容 / 运行期无效」展示

**官方包**

- [x] 存档点 CLI + 徽章
- [x] 拨钟 CLI + Prepare/`prepareAt` + Finalize 复位
- [x] 分机 `exec-agent` 全链路验收（通道推断单测 + `providesExecChannel` 启用探活；实机代理未起时仍走本机）