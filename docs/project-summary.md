# 质衡 · 产品概念地图

> **用途**：核心对象、事实分层、主链路、鉴权；**唯一产品总入口**——§7 专文清单、§8 数据结构 JSONC 地图。  
> **不是**：模块走读与修时代码路径（下钻 [business-modules.md](./business-modules.md)）、节点字段字典正文、部署/勾选表 —— 见 §7。  
> 英文：[project-summary.en.md](./project-summary.en.md)

---

## 1. 工作区地图


| 目录 | 角色 |
| ---- | ---- |
| `qualitest/` | 主平台后端（Spring Boot）+ `qualitest-ui/` 前端 SPA |
| `qualitest-demo-mall/` | 可选商城接口靶场（独立 Compose；快照/还原经存档点插件） |
| `qualitest-demo-host/` | 私有运维 Compose / 种子 / golden SQL |
| `qualitest-intellij-plugin/` | IDEA：扫描 Java Controller → 上传（其它栈用 MCP `import_apis`） |
| `qualitest-plugin-*` | 官方平台插件（一插件一仓；契约 [platform-plugins.md](./platform-plugins.md)） |


前后端经 REST/JSON 通信；跑流与调试默认打项目环境的 `baseUrl`（Demo 常见 `http://localhost:8801`）。

---

## 2. 核心对象

```mermaid
flowchart TB
  P[测试项目 TestProject] --> E[环境 Environment<br/>baseUrl / 是否允许还原]
  P --> A[接口资产 TestProjectApi]
  P --> F[测试流 TestFlow<br/>graph_json]
  P --> V[素材库 Asset<br/>口令 / 文件 storagePath]
  P --> Auth[项目鉴权 auth_profiles<br/>authProfiles]
  F --> R[Run 执行记录]
  A --> Auth
```




| 对象       | 一句话                                                         |
| -------- | ----------------------------------------------------------- |
| **测试项目** | 隔离边界：成员、Token、接口、流、素材、鉴权都挂项目                                |
| **环境**   | 被测 `baseUrl`；可选「允许还原被测数据」。项目级跑流并发默认 **按环境串行**（可改并行；排队见运行中心） |
| **接口资产** | method/path/schema/测值/鉴权 mode；来自 IDEA 插件、MCP `import_apis`、Web 维护或模板预制 |
| **测试流**  | 画布图（固定 8 种节点）；改图走 AI Staging 或属性面板                          |
| **素材库**  | 可复用测值；登录口令优先 `{{asset.*}}`；文件走 `storagePath` → multipart    |
| **Run**  | 一次执行；trigger 先返 `runId`、按节点落库，详情可边跑边看；含时间线、HTTP、审计步（`run_config` / `snapshot`） |

`test_project` 行级形状（存本行 ≠ 全归项目模块改；模块字母见 [business-modules.md](./business-modules.md)）：

```jsonc
{
  "testProjectId": "1",
  "projectName": "商城联调",                 // C 生命周期
  "ownerId": "1",                            // C
  "delStatus": 0,                            // C；仅软删，无归档态
  "runConcurrencyMode": "serial_by_env",     // C；parallel | serial_by_env
  "allowPause": true,                        // C
  "openHttpAllowExternal": false,            // C；仅开放入站开跑
  "inspectionProfile": {                     // C；诊断码 → ERROR|WARNING|OFF；权威示例见 §8
    "RUN_READINESS_AUTH": "WARNING"
  },
  "apiCount": 12,                            // C 缓存，以接口表为准；Dashboard 另有实时 COUNT
  "lastApiSyncTime": "2026-03-26T00:00:00Z", // C 缓存，以最近导入/保存时间为准
  "authProfiles": [],                        // H 权威；列 auth_profiles；写入走 REPLACE_ALL / SKIP_EXISTING_NAME / MERGE_BY_ID
  "assetVariables": []                       // J 权威；列 asset_variables；写入走 REPLACE_ENTRY / MERGE_FIELDS / SKIP_EXISTING_KEY；updateTestProject 不写本列
}
```

接口资产 / 测值 JSON 见 [http-config-and-values.md](./http-config-and-values.md)；素材条目见 [assets.md](./assets.md)。

跑流变量：`{{flow.*}}` · `{{env.*}}` · `{{asset.*}}`（详见 [flow-variables-and-values.md](./flow-variables-and-values.md)）。断言左值见 [test-flow-nodes.md](./test-flow-nodes.md)。

---

## 3. 事实分层（防多口径）

解耦 ≠ 多套权威。读法：

| 类型 | 含义 | 例子 |
| ---- | ---- | ---- |
| **故意分层** | 生命周期不同，各有真相，勿合并成一套 | 模板种子 vs 已 Apply 的项目接口/流；鉴权 Profile ≠ 请求 `requestValue.auth` ≠ 运行期补头 |
| **共享核心 + 多入口** | 入口可多，权威列 / 解析器只一套 | 调试台与跑流共用鉴权解析；Web / Staging / MCP 都写同一 `graphJson` |

**接口侧**（形状全文 [http-config-and-values.md](./http-config-and-values.md)）：

```jsonc
{
  // 【共享配置】传参/响应声明；节点弹窗可写回接口
  "requestConfig": { /* method、params、body schema */ },
  "responseConfig": { /* expectedResponseKind、responses */ },

  // 【调试台测值】仅调试台读写；跑流不读、不回落
  "requestValue": { /* headers / cookies / query / path / body / auth */ }

  // 节点另有 data.requestValue（同形分仓）；跑流只认节点自己的
}
```

**鉴权三层**（细则 §5）：项目 `authProfiles` → 接口/节点各自 `requestValue.auth` → 运行期 `AuthHeaderResolver` 补托管头。

**流图真相**：只在 `test_flow.graphJson`；AI Staging 是提案，✓ 确认后才与人手保存同一落盘路径。

改交界行为时：先对权威，再双侧核对 → [business-modules.md §3](./business-modules.md) 修时必看路径；前后端同语义实现 → [§4](./business-modules.md)。

---

## 4. 主链路（人可复现）

```text
接口入库（IDEA 插件 / MCP import_apis / Web）
  → 调试台单接口验证（选环境）
  → 新建/打开测试流
  → AI 助手自然语言造流或修复
  → Staging 逐项 ✓ 确认（禁止空 nodes 当成功）
  → 保存（画布可见节点）
  → Run → 看详情 / 失败则 AI 修复或手改
```


| 原则          | 说明                                        |
| ----------- | ----------------------------------------- |
| **改图画布**    | Web AI → Staging → 保存；规则见 [ai-staging.md](./ai-staging.md)；MCP **默认只能看**，成员角色可赋写流 / 跑流 / 导接口，场景见 [mcp.md §0](./mcp.md) |
| **Staging** | ✓ = 确认提案；删除类 ✓ = 唯一确认；空 `nodes` 不算成功 |
| **鉴权**      | 挂**项目**，不挂环境；见 §5                         |
| **写库场景**    | 靶场先加载场景；节点可勾「执行前快照」；存档走库存档点插件（`sdap`） |


验收口径与 Agent 铁律见 [全面测试手册.md](./全面测试手册.md) §B.0.1。

---

## 5. 项目鉴权

配置在测试项目设置抽屉「项目鉴权」。造流 Normalizer、Run、调试台共用同一解析器。调试台在 Headers 顶部展示算出的托管头，发送前替换 `{{asset.*}}`；取消勾选即不发送，跑流时节点上取消勾选的托管头同样不再要求凭证来源。

### 5.1 模板与 Profile


| 概念                      | 要点                                                                          |
| ----------------------- | --------------------------------------------------------------------------- |
| `test_project_template` | 一份模板可含多条 Profile；内置 RuoYi Bearer / Session、商城双端 Bearer           |
| Apply                   | 勾选后按条拷入项目 `authProfiles`（**新生成 id**；按 **Profile 名** 逐条跳过）；按 `templateApis[]` 插入预制接口（已有 method+path **跳过**；作者期 `testProjectApiId` 为雪花字符串，种子时换新主键）；可选种子 `templateEnvs`（填建项占位环境 URL，已定制不覆盖；`envVariables` 同 key 不覆盖；**同名端跳过仍补**）与 `templateAssets`（条目 `{key,value,remark}`→素材库，**同名端跳过仍补素材**；内置管理端 `adminAuth`、客户端 `clientAuth`；含 `name`/`kind` 旧写法导入即报错）与 `templateFlows`（同名流跳过；HTTP 作者期雪花 id **remap** 为项目 apiId；登录 HTTP body 引用 `{{asset.*}}`）；Profile 取模板 `authProfiles[]` 各条的 match / 托管头 / 响应约定（Profile 不含接口列表）；托管头不完整时按该条 `credential`、再按 asset 对齐登录流 extracts 派生，仍无法派生则拒绝该条 |
| 新建项目                    | **至少勾一套**；商城双端勾「商城双端 Bearer」一套即可                                  |
| 免登                      | **运行期只认接口** `auth.mode=none`；预制 `apis[]` 仅建项种子（缺 mode 拒收），不当第二本花名册 |
| 空配置                     | 空 Profile 时**无**免登兜底；非法 auth JSON **硬拒**；有 Profile 但 apis 空 → 设置页黄条提示补模板 |




### 5.2 三层叠加


| 层级                | 要点                                                                            |
| ----------------- | ----------------------------------------------------------------------------- |
| 项目 `authProfiles` | 头模板（`headerName` + `headerValueTemplate`）+ 预制 `apis[]`；未命中 `pathPrefix` **不加托管头** |
| 接口 `auth.mode`    | **必填** `none` / `inherit` / `override`（Web / MCP / IDEA 写入均须带；空配置非法）；`inherit` → 项目 Profile；`none` 不加头；`override` 用本接口头模板。IDEA 按免登注解自判 `none`/`inherit` |
| 节点 `requestValue`  | 托管头**仅运行期**按项目配置补，设计期不落节点；`requestValue.headers` 里显式写的头优先，`requestValue.auth` 可覆盖接口鉴权 |


**匹配**：接口指定 `authProfileId` 优先；否则最长 `pathPrefix`；无人命中则不加托管头。**禁止** `pathPrefix="/"`。

**登录抽凭证**：登录流 HTTP `extracts` 的 `name` 写完整路径（如 `asset.adminAuth.token`）进素材库；Profile 托管头引用 `{{asset.adminAuth.token}}` 等。**补头只认接口 `auth.mode`**（`none` 不加；`inherit`→Profile；`override`→接口头），不按预制口 / extracts 跳过。缺凭证来源不硬拦补头，真跑占位失败；由人/AI 后补来源。上传改接口行须带 mode；接口可选 **上传保护**（`sync_protected` / `syncProtected` 为 `0/1`），`1` 则导入整条跳过（**项目模板种子预制口默认 `1`**），`0` 后可覆盖。

### 5.3 双端与门禁


| 端   | 典型 path                   | extract                       |
| --- | ------------------------- | ----------------------------- |
| 客户端 | `/api/account/auth/login` | `$.data.token` → `asset.clientAuth.token` |
| 管理端 | `/login`                  | `$.token` → `asset.adminAuth.token`       |


- **同端**：开头只登录一次（或挂登录子流），后续靠托管 Bearer 复用 `asset.*`（HTTP 成功后 extract 落盘，跨 Run 可探活）。内置预制登录流为 **探活再登录**：`successCheck.status: {mode:whitelist, successValues:[200,401,403]}` 探活 + Condition(`http.status=200` 且 `http.expectedMatch`)，有效则跳过登录。接口 `responseConfig.expectedResponseKind`（默认 json）为期望形态唯一配置；跑流只对照。
- **双端同图**：两套登录、两套 extracts；**禁止**覆盖同一凭证路径（硬拦 `AUTH_LOGIN_FLOWKEY_COLLISION`）。
- **缺凭证**：不再产出 `AUTH_TOKEN_MISSING` 硬拦；真跑时 `{{asset.*}}` / `{{flow.*}}` 占位未定义才失败。托管头仅运行期补、设计期不落节点（无 soft 提示码）。Stage × CODE 总表见 [flow-contract-2.0.md §2.2](./flow-contract-2.0.md)。
- **AI 改 Profile**：`list_project_auth_profiles`（只读）+ `upsert_auth_profile`（半自动确认 / 全自动直写）；下一轮可带 `runRiskWarnings`。细则见 [ai-staging.md](./ai-staging.md) · [faq.md](./faq.md)。
- HTTP 节点凭证行提示；Run 鉴权失败可用「AI 修复」。
- 凭证可落在 extract→asset/flow、场景 inSeed、或环境变量等；**口令勿明文塞进图**，可复用账号优先素材库。

验收步骤见手册 **T1.2**（项目模板）、**T1.8**（登录子流）、§F #21/#24。用法（导入导出 / 另存）见 [project-template.md](./project-template.md)。

### 5.4 写操作与快照

HTTP 节点可勾 **执行前快照**（`snapshotBefore`，测试流节点配置）。打档失败策略由环境存档点插件 config 的 `onSnapshotFailure` 决定：`abort` 中止 Run，`continue` 记失败后继续节点（不再策略级暂停）。执行经平台插件 `qualitest.sut-db-archive-point`（被测机 `sdap` + 项目 `bindAlias`）；环境须启用该插件并开启 `allowDestructiveReset`；未开总闸时 checkpoint 静默跳过。每次打点使用新 saveId，不覆盖同节点旧档。存档范围为挂载 store 整包（非按表）。**开启破坏性还原总闸时同一环境串行跑。** 插件 zip 在侧栏 **平台配置 → 插件管理**上传到质衡本机（`POST /project/pluginHost/install`，包登记全站共享）；被测机 CLI 仍须单独安装。

HTTP 节点可配 **重试直到通过**（`retryUntil`）：最多请求 N 次（默认 1）、间隔 M ms、可选 `until` 通过条件（等异步业务状态到位时反复查询同一接口）。

---



## 6. AI、Staging 与常见门禁

细则：[ai-staging.md](./ai-staging.md) · [flow-variables-and-values.md](./flow-variables-and-values.md) · [assets.md](./assets.md) · [faq.md](./faq.md)

| 主题      | 口径                                                     |
| ------- | ------------------------------------------------------ |
| 造流提示   | 画布 AI **手输短提示**或粘贴提示集；商城业务正文与测值见 demo [ai-test-flow-prompts.md](../../qualitest-demo-mall/docs/ai-test-flow-prompts.md)，勿再写登录句 |
| 造流      | 提示集 + 真实 apiId；长流**新对话 + 短提示**；本轮无 Staging 摘要 = 未落盘；鉴权可 `list_project_auth_profiles` / `upsert_auth_profile`；请求可带 `runRiskWarnings` |
| Staging | 全部 ✓ 再保存；删除 ✓ 无二次弹窗；MCP 不能 `submit`；半自动素材/鉴权提案须聊天侧确认 |
| 失败路径    | 「预期业务拒绝」+ 字面量；成功路径才用 `{{asset.*}}`                     |
| 素材 / 文件 | 口令进素材库；file → `storagePath` → multipart                |
| MCP     | 默认只能看；写流 / 跑流 / 导接口由成员角色 `mcp:*` 决定；前后端场景见 [mcp.md §0](./mcp.md) |


---



## 7. 文档索引

| 文档 | 何时看 |
| ---- | ------ |
| **本文** | 对象、事实分层、主链路、鉴权；§8 形状地图 |
| [business-modules.md](./business-modules.md) | 修时下钻：模块地图、交界、必看路径、前后端同语义 |
| [code-walk/00-index.md](./code-walk/00-index.md) | 按模块走读代码：打开哪些文件、按什么顺序读；简化清单见 [code-walk/Y-simplify.md](./code-walk/Y-simplify.md) |
| [http-config-and-values.md](./http-config-and-values.md) | 接口结构 / 测值 JSONC |
| [test-flow-nodes.md](./test-flow-nodes.md) | 节点与断言方言；图外壳 `meta` |
| [flow-contract-2.0.md](./flow-contract-2.0.md) | 流契约 2.0 / Stage × CODE / `issues[]` |
| [run-persistence.md](./run-persistence.md) | Run 落盘：`step_details` / 暂停态 / `out_summary` |
| [ai-staging.md](./ai-staging.md) | AI Diff / Staging；patch / `toolTrace` JSONC |
| [mcp-tool-io.md](./mcp-tool-io.md) | MCP/AI 工具 I/O、IDEA 导入对照、SSE |
| [debug-and-suite.md](./debug-and-suite.md) | 调试 WirePack、测试套件 |
| [flow-variables-and-values.md](./flow-variables-and-values.md) | 跑流变量与 HTTP 测值语义 |
| [assets.md](./assets.md) | 素材库与测参文件 |
| [project-template.md](./project-template.md) | 模板勾选 / 导入导出 / 另存 |
| [platform-plugins.md](./platform-plugins.md) | 平台插件契约；Invoke 信封 |
| [plugin-system-gaps.md](./plugin-system-gaps.md) | 插件完备性缺口、拟增口子与补强优先级 |
| [platform-ops-exec-channel.md](./platform-ops-exec-channel.md) | 执行通道协议（代理 HTTP 权威） |
| [mcp.md](./mcp.md) | MCP 权限与人话场景（形状见 mcp-tool-io） |
| [faq.md](./faq.md) | 日常使用疑问 |
| [全面测试手册.md](./全面测试手册.md) | T1→T3 验收与 §F/§G |
| [deploy.md](./deploy.md) | 部署 / Compose |
| [testing-conventions.md](./testing-conventions.md) | 工程测试约定 |
| [ROADMAP.md](../ROADMAP.md) | 排期与待办 |
| [Demo AI 提示集](../../qualitest-demo-mall/docs/ai-test-flow-prompts.md) | 靶场造流提示正文 |

---

## 8. 数据结构 JSONC 地图

形状正文在专文；本节只做**权威指针**与冗余归属。查字段从这里下钻。

| 结构 | 权威专文 | 代码落点（摘要） | 备注 |
| ---- | ---- | ---- | ---- |
| 接口 `requestConfig` / `responseConfig` / `requestValue` / auth | [http-config-and-values.md](./http-config-and-values.md) | `ApiRequest*` / 接口表 JSON 列 | Profile 同文 §3；模板种子另见 template §1 |
| 项目 `authProfiles` / `responseConvention` | 同上 + [project-template.md](./project-template.md) §1 | `test_project.auth_profiles` | 概念见本文 §5；faq 勿另起权威 |
| 素材条目 | [assets.md](./assets.md) | `asset_variables` | |
| `inspectionProfile` | 本文 §2 示例 | `InspectionProfileSupport` | 诊断码 → ERROR\|WARNING\|OFF |
| 图节点 `data` / 节点壳 | [test-flow-nodes.md](./test-flow-nodes.md) | `FlowNodeType` / Handlers | |
| 图外壳 `meta` | [test-flow-nodes.md](./test-flow-nodes.md)「图外壳」 | `GraphMeta` | schemaVersion / viewport / layout |
| 契约 `in`/`out`/入口/return | [flow-contract-2.0.md](./flow-contract-2.0.md) | 交付 / 入口 Handler | 节点字段字典仍认 test-flow-nodes |
| validate `issues[]` | [flow-contract-2.0.md](./flow-contract-2.0.md) | `FlowIssue` | |
| 项目模板包 | [project-template.md](./project-template.md) §1 | `TestProjectTemplate` / Apply | |
| Run `step_details` / 暂停态 / `out_summary` | [run-persistence.md](./run-persistence.md) | `StepResultWriter` 等 | |
| Staging patch / `toolTrace` / 提案 | [ai-staging.md](./ai-staging.md) §9 | `FlowDesignPatch` / meta | |
| MCP/`submit_*` / `import_apis` / SSE | [mcp-tool-io.md](./mcp-tool-io.md) | MCP tools / `FlowExternalChangeEvent` | 权限场景见 mcp.md |
| IDEA 导入包 | [mcp-tool-io.md](./mcp-tool-io.md) §3.1 | `ApiImportParams` | 与 MCP items 字段名不完全同一套 |
| 接口测值 `requestValue.headers`/`cookies` | [http-config-and-values.md](./http-config-and-values.md) | 接口表 `request_value` | 顶层 `headers`/`cookies` 列已删除 |
| `api_health_*` | 流图表缓存；网页保存与 MCP/增量写图后都会刷新 | `test_flow` | 列表健康灯以缓存为准，源是图 + 接口库 |
| 接口行 `api_group` 文字 | 分组表点号路径；详情展示按 `apiGroupId` 取分组表 | `test_project_api.api_group` | 改分组名会回写文字列 |
| WirePack / 套件 | [debug-and-suite.md](./debug-and-suite.md) | `DebugHttpWirePack*` / `TestSuite*` | |
| 插件说明书骨架 / Invoke 信封 | [platform-plugins.md](./platform-plugins.md) | `PluginInvokeRequest` | 各插件 args → 插件仓 `design.md` |
| 执行代理 HTTP | [platform-ops-exec-channel.md](./platform-ops-exec-channel.md) | ExecAgent 通道 | 插件 design 只保留说明书 + 指针 |

**疑似冗余（权威归属）**

| 形状 | 只认 | 其它出现处 |
| ---- | ---- | ---- |
| authProfiles / auth.mode | http-config + template §1 | 本文 §5 概念；faq 排障 |
| 节点壳 | test-flow-nodes | flow-contract 只留契约差异 |
| 执行代理协议 | platform-ops-exec-channel | exec-agent `design.md` 指针 |
| 文档索引表 | **仅**本文 §7 | business-modules / AGENTS 回链 |


