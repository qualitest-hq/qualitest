# 质衡 · 产品概念地图

> **用途**：一屏看清「系统里有什么、主链路怎么走、文档去哪找」。  
> **不是**：部署手册、节点字段字典、测试勾选表 —— 那些见文末索引。  
> 英文：[project-summary.en.md](./project-summary.en.md)

---

## 1. 工作区地图


| 目录                           | 角色                                         |
| ---------------------------- | ------------------------------------------ |
| `qualitest/`                 | 主平台后端（Spring Boot）+ `qualitest-ui/` 前端 SPA |
| `qualitest-demo-mall/`            | 可选商城接口靶场（独立 Compose；快照/还原经存档点插件）  |
| `qualitest-intellij-plugin/` | IDEA 插件：扫描 Java Controller → 上传（可选；其它栈用 MCP `import_apis`） |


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


跑流变量：`{{flow.*}}` · `{{env.*}}` · `{{asset.*}}`（详见 [flow-variables-and-values.md](./flow-variables-and-values.md)）。断言左值见 [test-flow-nodes.md](./test-flow-nodes.md)。

---



## 3. 主链路（人可复现）

```text
接口入库（IDEA 插件 / MCP import_apis / Web；**旧导入字段整批拒收，须升级插件或按新契约重导**）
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
| **鉴权**      | 挂**项目**，不挂环境；见 §4                         |
| **写库场景**    | 靶场先加载场景；节点可勾「执行前快照」；存档走库存档点插件（`sdap`） |


验收口径与 Agent 铁律见 [全面测试手册.md](./全面测试手册.md) §B.0.1。

---



## 4. 项目鉴权

配置在测试项目设置抽屉「项目鉴权」。造流 Normalizer、Run、调试台共用同一解析器。调试台在 Headers 顶部展示算出的托管头，发送前替换 `{{asset.*}}`；取消勾选即不发送，跑流时节点上取消勾选的托管头同样不再要求凭证来源。

### 4.1 模板与 Profile


| 概念                      | 要点                                                                          |
| ----------------------- | --------------------------------------------------------------------------- |
| `test_project_template` | 一行模板 = 一条 Profile；内置 RuoYi Bearer / Session、客户端 Bearer、管理端 Bearer           |
| Apply                   | 勾选后拷入项目 `authProfiles`（**新生成 id**）；按 `templateApis[]` 插入预制接口（已有 method+path **跳过**；作者期 `testProjectApiId` 为雪花字符串，种子时换新主键）；可选种子 `templateEnvs`（填建项占位环境 URL，已定制不覆盖；`envVariables` 同 key 不覆盖；**Profile 同名跳过仍补**）与 `templateAssets`（条目 `{key,value,remark}`→素材库，**Profile 同名跳过仍补素材**；内置管理端 `adminAuth`、客户端 `clientAuth`；含 `name`/`kind` 旧写法导入即报错）与 `templateFlows`（同名流跳过；HTTP 作者期雪花 id **remap** 为项目 apiId；登录 HTTP body 引用 `{{asset.*}}`）；Profile 取 `authProfiles[0]` 的 match / 托管头 / 响应约定（Profile 不含接口列表）；托管头不完整时依次从登录流 extracts、`authProfiles[0].credential` 派生，仍无法派生则拒绝该条 |
| 新建项目                    | **至少勾一套**；商城双端建议先「管理端 Bearer」再「客户端 Bearer」                                  |
| 免登                      | **运行期只认接口** `auth.mode=none`；预制 `apis[]` 仅建项种子（缺 mode 拒收），不当第二本花名册 |
| 空配置                     | 空 Profile 时**无**免登兜底；非法 auth JSON **硬拒**；有 Profile 但 apis 空 → 设置页黄条提示补模板 |




### 4.2 三层叠加


| 层级                | 要点                                                                            |
| ----------------- | ----------------------------------------------------------------------------- |
| 项目 `authProfiles` | 头模板（`headerName` + `headerValueTemplate`）+ 预制 `apis[]`；未命中 `pathPrefix` **不加托管头** |
| 接口 `auth.mode`    | **必填** `none` / `inherit` / `override`（Web / MCP / IDEA 写入均须带；空配置非法）；`inherit` → 项目 Profile；`none` 不加头；`override` 用本接口头模板。IDEA 按免登注解自判 `none`/`inherit` |
| 节点 `requestValue`  | 托管头**仅运行期**按项目配置补，设计期不落节点；`requestValue.headers` 里显式写的头优先，`requestValue.auth` 可覆盖接口鉴权 |


**匹配**：接口指定 `authProfileId` 优先；否则最长 `pathPrefix`；无人命中则不加托管头。**禁止** `pathPrefix="/"`。

**登录抽凭证**：登录流 HTTP `extracts` 的 `name` 写完整路径（如 `asset.adminAuth.token`）进素材库；Profile 托管头引用 `{{asset.adminAuth.token}}` 等。**补头只认接口 `auth.mode`**（`none` 不加；`inherit`→Profile；`override`→接口头），不按预制口 / extracts 跳过。缺凭证来源不硬拦补头，真跑占位失败；由人/AI 后补来源。上传改接口行须带 mode；接口可选 **上传保护**（`sync_protected` / `syncProtected` 为 `0/1`），`1` 则导入整条跳过（**内置模板预制口默认 `1`**），`0` 后可覆盖。

### 4.3 双端与门禁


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

### 4.4 写操作与快照

HTTP 节点可勾 **执行前快照**（`snapshotBefore`，测试流节点配置）。打档失败策略由环境存档点插件 config 的 `onSnapshotFailure` 决定：`abort` 中止 Run，`continue` 记失败后继续节点（不再策略级暂停）。执行经平台插件 `qualitest.sut-db-archive-point`（被测机 `sdap` + 项目 `bindAlias`）；环境须启用该插件并开启 `allowDestructiveReset`；未开总闸时 checkpoint 静默跳过。每次打点使用新 saveId，不覆盖同节点旧档。存档范围为挂载 store 整包（非按表）。**开启破坏性还原总闸时同一环境串行跑。** 插件 zip 在侧栏 **测试管理 → 插件管理**上传到质衡本机（`POST /project/pluginHost/install`，包登记全站共享）；被测机 CLI 仍须单独安装。

HTTP 节点可配 **重试直到通过**（`retryUntil`）：最多请求 N 次（默认 1）、间隔 M ms、可选 `until` 通过条件（等异步业务状态到位时反复查询同一接口）。

---



## 5. AI、Staging 与常见门禁

细则：[ai-staging.md](./ai-staging.md) · [flow-variables-and-values.md](./flow-variables-and-values.md) · [assets.md](./assets.md) · [faq.md](./faq.md)

| 主题      | 口径                                                     |
| ------- | ------------------------------------------------------ |
| 提示词两层   | **平台**造流动词 · **项目芯片**可选（鉴权模板 `template_prompts` 默认可为空；**不**内置靶场业务步骤）；商城业务正文与测值见 demo [ai-test-flow-prompts.md](../../qualitest-demo-mall/docs/ai-test-flow-prompts.md)，勿再写登录句 |
| 造流      | 提示集 + 真实 apiId；长流**新对话 + 短提示**；本轮无 Staging 摘要 = 未落盘；鉴权可 `list_project_auth_profiles` / `upsert_auth_profile`；请求可带 `runRiskWarnings` |
| Staging | 全部 ✓ 再保存；删除 ✓ 无二次弹窗；MCP 不能 `submit`；半自动素材/鉴权提案须聊天侧确认 |
| 失败路径    | 「预期业务拒绝」+ 字面量；成功路径才用 `{{asset.*}}`                     |
| 素材 / 文件 | 口令进素材库；file → `storagePath` → multipart                |
| MCP     | 默认只能看；写流 / 跑流 / 导接口由成员角色 `mcp:*` 决定；前后端场景见 [mcp.md §0](./mcp.md) |


---



## 6. 文档索引


| 文档                                                               | 何时看             |
| ---------------------------------------------------------------- | --------------- |
| **本文** | 概念、鉴权、主链路 |
| [business-modules.md](./business-modules.md) | 业务模块地图、走读顺序、交界（故意分层 vs 共享核心） |
| [test-flow-nodes.md](./test-flow-nodes.md) | 8 种节点与断言方言 |
| [ai-staging.md](./ai-staging.md) | AI Diff / Staging 确认；含 `toolTrace` 排障口径 |
| [flow-variables-and-values.md](./flow-variables-and-values.md) | 跑流变量与 HTTP 测值 |
| [assets.md](./assets.md) | 素材库与测参文件 |
| [faq.md](./faq.md) | 日常使用疑问（非冒烟专项） |
| [全面测试手册.md](./全面测试手册.md) | T1→T3 验收与 §F/§G |
| [mcp.md](./mcp.md) | MCP Token；默认可只读；写流 / 跑流 / 导接口看成员角色；§0 人话场景（前后端）；顶栏规程含单功能/整项目提示词 |
| [deploy.md](./deploy.md) | 部署 / Compose |
| [testing-conventions.md](./testing-conventions.md) | 工程测试约定 |
| [ROADMAP.md](../ROADMAP.md) | 排期与待办 |
| [Demo AI 提示集](../../qualitest-demo-mall/docs/ai-test-flow-prompts.md) | 靶场造流提示正文 |


