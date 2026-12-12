# 质衡 · 业务模块地图

> **用途**：按产品职责拆模块，供人逐个走读；交界区区分「故意分层」与「共享核心 + 多入口」，避免把解耦当成多口径。  
> **不是**：字段字典、节点契约、部署手册 —— 那些见文末索引与 [project-summary.md](./project-summary.md)。  
> **边界**：业务主体在 `qualitest-system`；HTTP 入口在 `qualitest-admin`；前端在 `qualitest-ui/apps/web`。Maven 分包仅是部署边界，不等于业务模块。

---

## 0. 仓库与导航骨架

| Maven 模块 | 业务角色 |
|---|---|
| `qualitest-admin` | REST、MCP HTTP、`open-http` |
| `qualitest-system` | 测试域 + AI + 流引擎 + 插件 + 接口导入/调试 + 文件存储 |
| `qualitest-framework` | 登录/JWT、权限切面、项目 Token 过滤器 |
| `qualitest-common` | 基类、`ProjectController`（项目 Token） |
| `qualitest-quartz` / `qualitest-generator` | 定时任务 / 代码生成（非测试产品核心，本文不展开） |

**侧边栏（种子菜单）**：测试管理（项目 / 成员 / 模板 / 角色 / 插件）、AI 管理、首页；系统管理/监控/工具不在本文范围。

**项目内隐藏路由**：项目详情、流列表、套件、插件挂载、画布、模板画布 —— 见 `qualitest-ui/apps/web/src/router/index.js`。

**领域包根**：`qualitest-system/src/main/java/com/qualitest/{project,flow,api,ai,plugin,file,dashboard}`。

**项目 API Controller**：`qualitest-admin/.../controller/project/`。

**前端业务视图**：`qualitest-ui/apps/web/src/views/project/`。

---

## 1. 业务模块一览

按产品能力编号；走读顺序见 §3。

### A. 首页仪表盘

- **职责**：登录后首页：项目/流/接口/运行汇总、趋势、最近项目与 Run、待关注接口健康、快捷入口。
- **后端**：`controller/dashboard/DashboardController`；`com.qualitest.dashboard`
- **前端**：`views/index/`（路由 `/index`，菜单名「首页」）
- **拥有的事实**：聚合指标（无独立业务表，读项目/流/API/Run）。

### C. 测试项目（隔离边界）

- **职责**：项目 CRUD、跑流并发 / 暂停 / 开放入站外联 / 流检查档位等项目级策略；列表入口。项目 Token 挂在用户偏好（**K**）；MCP 写流/跑流/导接口能力挂在成员角色（**D** / **S**），不在本表。
- **后端**：`TestProjectController` → `ITestProjectService` / `domain/TestProject`
- **前端**：`views/project/testProject/index.vue`；详情 `detail.vue` + `ProjectSettingDrawer.vue`
- **拥有的事实**：表 `test_project`。一行上同时住着 **C 自有策略** 与 **H/J 权威列**（见下表）；勿把「落在项目行」当成「全归 C 改」。

#### C.1 `test_project` 字段归属

| 列 / 字段 | 权威模块 | 说明 |
|---|---|---|
| `project_name` / `owner_id` / `del_status` | **C** | 生命周期；仅软删，无归档态 |
| `run_concurrency_mode` / `allow_pause` / `open_http_allow_external` / `inspection_profile` | **C** | 设置抽屉与 Run / 入站策略 |
| `api_count` / `last_api_sync_time` | **C** 缓存 | 列表/最近项目用冗余计数；首页仪表盘另有实时 COUNT |
| `auth_profiles` | **H** | 存本行；解析与补头在 `project/auth/` |
| `asset_variables` | **J** | 存本行；`updateTestProject` 刻意不写该列 |

#### C.2 三线索引

| 线 | 路径 |
|---|---|
| 表 / Domain | `domain/TestProject`；DDL 见 `db/migration/V1__baseline.sql` |
| Service / HTTP | `TestProjectServiceImpl`；`controller/project/TestProjectController`（`/project/testProject`） |
| 页面 | `testProject/index.vue`（列表）；`detail.vue`；`components/ProjectSettingDrawer.vue` |

#### C.3 宽交界（挂在本行、权威在外）

| 交界 | 权威与写者 | 修 bug 时 |
|---|---|---|
| **H 鉴权** | 列 `auth_profiles`；模板 Apply / remap 见 **I**；运行补头只认 `AuthHeaderResolver` | 改生效头只动 Resolver；改种子/Apply 另看模板 |
| **J 素材** | 列 `asset_variables`；写者 = Asset CRUD + Run `AssetExtractPersistService`（+ 模板 Apply 合并） | 改合并语义对齐两写者；项目 update 不碰该列 |
| **S MCP** | Token（**K**）只绑项目身份；能力 = 成员角色 `mcp:read` / `mcp:flow:write` / `mcp:run` / `mcp:api:import`，经 `McpProjectGateResolver` | 改 MCP 能力只动角色 perm / Gate |

#### C.4 修时清单（C 周边）

- 改 MCP 工具是否出现 / 能否调用 → **D** 角色权限 + `McpProjectGateResolver`（协议 `serverInfo.mcp*Enabled` 为当前连接门控快照）。
- 改鉴权「发出去的头」→ `AuthHeaderResolver` / 共享模型，勿只改调试台或只改节点。
- 改素材合并 → Asset 管理路径与 extract 落盘对齐。
- 改列表 API 数 → 分清冗余 `api_count` 与 Dashboard 实时 COUNT。

### D. 项目成员与项目内 RBAC

- **职责**：谁可进哪个项目；项目内角色与细粒度能力（api / flow / suite / asset / **mcp:\*** …）。
- **后端**：`TestProjectMemberController`、`TestProjectMemberRoleController`；`project/enums/TestProjectMemberPerm`
- **前端**：`views/project/testProjectMember/`、`testProjectMemberRole/`
- **拥有的事实**：`test_project_member`、`test_project_member_role`、`test_project_member_role_perm`。  
  项目内能力以本表为准；平台登录账号仅作成员关联，不在本文展开。MCP 写流/跑流/导接口以本模块权限码为准（见 **S**）。

### E. 测试环境

- **职责**：被测 `baseUrl`、共享/私有、环境变量、破坏性还原总闸、跑流排队维度。
- **后端**：`TestProjectEnvController`；`TestProjectEnvServiceImpl`；`project/runhub/EnvRunConcurrencyService`
- **前端**：详情页环境选择、`EnvManageDialog.vue`、`PluginEnvSection.vue`
- **拥有的事实**：`test_project_env`（`baseUrl`、`envVariables`、`allowDestructiveReset` 等）。

### F. 接口资产（目录 + Schema + 测值）

- **职责**：method/path、分组、request/response schema、测值、单接口调试、同步保护、业务码等。
- **后端**：`TestProjectApiController`、`TestProjectApiGroupController`；`TestProjectApiServiceImpl`、`TestProjectApiEffectiveConfigResolver`
- **前端**：`detail.vue` + `ApiDesignTab.vue`；`api/project/testProjectApi.js`
- **拥有的事实**：`test_project_api`、`test_project_api_group`；行内 JSON（`requestConfig`、`responseConfig`、`requestValue`…）。

### G. 接口入库通道（IDEA / MCP / 合并规则）

- **职责**：外部批量导入、幂等合并、sync 影响分析；非 Web 主路径。
- **契约**：导入只认新版字段（如 `headerParams` / `requestValue` 等）；包内若仍带 `declaredHeaders`、`testValueConfig`、`configVersion` 等旧名会整批拒收，提示**升级 IDEA 插件**或按新契约重导。
- **后端**：`api/ProjectApiController`（如 `/api/project/importApis`）；`ApiImportServiceImpl`、`ApiImportMergeService`
- **前端**：无独立菜单（调试台 / MCP 间接使用）
- **拥有的事实**：写入 **F** 的 `test_project_api`；导入规则在 `api/util/*`、`api/service/*`。

### H. 项目鉴权（Profile + 接口 mode + 运行期补头）

- **职责**：`authProfiles`、pathPrefix 匹配、托管头模板、预制 apis 清单、响应约定；与跑流 / 调试台共用解析。
- **后端**：`project/auth/`（`ProjectAuthConfigSupport`、`ManagedAuthHeaderApplier`、`AuthHeaderResolver`）；`api/model/ProjectAuthConfig`、`ApiAuthConfig`
- **前端**：`ProjectSettingDrawer.vue`「项目鉴权」；接口级在 `ApiDesignTab.vue`
- **拥有的事实**：权威存储 **`test_project.auth_profiles`**；单次请求的鉴权选择落在接口/节点各自的 `requestValue.auth`（`none` / `inherit` / `override`）。  
  概念细则见 [project-summary.md §4](./project-summary.md)。

### I. 项目模板（建项种子 / 可导出模板包）

- **职责**：预制端鉴权种子、预制接口/环境/素材/流/提示词；Apply 进项目；作者期模板流画布（流图只读，接口结构可写回草稿）。
- **后端**：`TestProjectTemplateController`；`TestProjectTemplateServiceImpl`、`ProjectAuthTemplateApplyService`、`support/templatepack/`
- **前端**：`views/project/testProjectTemplate/`；`TemplateFlowCanvasView.vue`（复用流画布）
- **拥有的事实**：`test_project_template`（`templateApis`、`templateFlows`、`templateEnvs`、`templateAssets`、`authProfiles`…）。  
  用法见 [project-template.md](./project-template.md)。

### J. 素材库（asset 变量）

- **职责**：可复用测值、`{{asset.*}}`、文件 `storagePath`；登录 extract 落盘目标。
- **后端**：`TestProjectAssetController`；跑流 `flow/context/AssetExtractPersistService`
- **前端**：项目设置 / 素材相关 UI；流属性中 asset 引用联动
- **拥有的事实**：主要 **`test_project.asset_variables`**（JSON）。  
  详见 [assets.md](./assets.md)。

### K. 用户项目偏好

- **职责**：每人每项目默认环境等。
- **后端**：`TestProjectUserSettingController`
- **前端**：详情页环境记忆等
- **拥有的事实**：`test_project_user_setting`。

### L. 测试流设计与元数据

- **职责**：流 CRUD、目录分组、图 JSON 持久化、校验、编辑租约、SSE 变更。
- **后端**：`TestFlowController`、`TestFlowGroupController`、`TestFlowEventsController`（同前缀 `/project/testFlow`）；`TestFlowServiceImpl`；`flow/validate/`、`flow/model/GraphJson`
- **前端**：`views/project/testFlow/`（列表、画布、stores、panels）
- **拥有的事实**：`test_flow`（`graphJson` 等）、`test_flow_group`。  
  节点方言见 [test-flow-nodes.md](./test-flow-nodes.md)。

### M. 流执行引擎（Run / Step / 变量 / 节点）

- **职责**：触发 Run、逐步落库、占位符、HTTP/子流/断言/脚本/插件节点、快照、开放入站交付。
- **后端**：`com.qualitest.flow`（`run/TestFlowExecutor`、`node/impl/*`、`http/`、`context/`、`snapshot/`）；`TestFlowExecutionServiceImpl`；`TestFlowRunController`
- **前端**：`RunDetailPanel.vue`、`ProjectRunHubDialog.vue`、`useFlowScenarioRun.ts`
- **拥有的事实**：`test_flow_run`、`test_flow_run_step`；运行时上下文（非表：`FlowRunContext`）。  
  变量口径见 [flow-variables-and-values.md](./flow-variables-and-values.md)。

### N. 运行中心 / 套件批量跑

- **职责**：按环境串并行队列；套件编排多流/多场景批量 Run。
- **后端**：`TestSuiteController`、`TestSuiteRunController`；`ProjectRunHubServiceImpl`、`TestSuiteRunServiceImpl`
- **前端**：`TestSuiteList.vue`、运行中心入口组件
- **拥有的事实**：`test_suite`、`test_suite_item`、`test_suite_run`、`test_suite_run_item`。

### O. 开放 HTTP 入站（流对外入口）

- **职责**：`/open-http/{projectId}/**` 触发图执行，鉴权在图内。
- **后端**：`openhttp/OpenHttpIngressController`；`flow/openhttp/OpenHttpIngressService`
- **前端**：流入口节点配置、路由文档类 UI
- **拥有的事实**：路由登记在 `flow/openhttp/OpenHttpRoute*`；与 `test_flow` 图内 entry 绑定。

### P. 平台插件（全局包 + 项目挂载 + 环境绑定）

- **职责**：zip 安装、manifest、环境 exec 通道、项目挂载、流内 PluginAction 节点、快照插件联动。
- **后端**：`PluginHostController`；`com.qualitest.plugin` + `flow/node/impl/PluginActionNodeHandler`
- **前端**：`views/project/pluginHost/`；`testProject/plugins.vue`、`PluginProjectMountPanel.vue`
- **拥有的事实**：`test_plugin_package`、`test_plugin_project_mount`、`test_plugin_env_binding`。  
  契约见 [platform-plugins.md](./platform-plugins.md)、[platform-ops-exec-channel.md](./platform-ops-exec-channel.md)。

### Q. AI 造流 / Staging / 接口设计助手

- **职责**：自然语言改图 Diff、单元确认、接口设计 patch；Web 与 MCP 工具共用 normalizer/merger。
- **后端**：`TestFlowAiController`、`TestApiAiController`、`AiChatController`；`ai/scenario/flow`、`ai/scenario/apidesign`、`ai/tools/flow`
- **前端**：`AiDesignChatPanel.vue`、`aiStagingStore.ts`、`ApiDesignTab` 侧 AI
- **拥有的事实**：会话消息在 `ai_chat_*`；**图真相仍在 `test_flow.graphJson`**；Staging 为提案态（前端 store + 确认 API）。  
  细则见 [ai-staging.md](./ai-staging.md)。

### R. AI 平台配置与观测

- **职责**：LLM 厂商/模型、连接测试、平台提示词模板、会话审计。
- **后端**：`AiLlm*Controller`、`AiPromptTemplateController`；`ai/domain`、`ai/llm`
- **前端**：`views/ai/aiLlmVendor|aiLlmModel|aiPromptTemplate|aiChatSession|aiChatMessage`
- **拥有的事实**：`ai_llm_vendor`、`ai_llm_model`、`ai_prompt_template`、`ai_chat_session`、`ai_chat_message`。

### S. MCP 与外部 Agent 集成

- **职责**：Streamable HTTP JSON-RPC、项目 Token 门禁、与 `ai/tools` 同套写流/跑流/导接口能力；Skill 规程下发。
- **后端**：`web/mcp/McpStreamableHttpController`；`ai/mcp`（含 `McpProjectGateResolver`）；`/common/mcpAgentGuides`
- **前端**：`api/common/mcpAgentGuides.js`；项目设置抽屉提供 Token / 连接说明；MCP 能力在成员角色配置
- **拥有的事实**：会话在 `ai/mcp/protocol/McpSession*`；能力由 **D** 成员角色 `mcp:*` 推导（`McpProjectGates`）；Token 在 **K**。  
  人话场景见 [mcp.md §0](./mcp.md)。

### T. 调试 HTTP 与请求脚本（Workbench）

- **职责**：调试台单发请求、脚本试跑；与跑流 HTTP 构建共享模型。
- **后端**：`test/TestHttpForwardController`、`test/TestApiScriptController`；`api/service/impl/DebugHttpForwardServiceImpl`
- **前端**：`useApiDebugSend.js`、`apiDetailRequestWorkbench.js`；`api/test/httpWire.js`
- **拥有的事实**：不持久化 Run；临时 wire 结果。

### U. 文件对象存储（支撑素材上传）

- **职责**：本机 / RustFS / 七牛等上传，供素材 multipart、`storagePath`。
- **后端**：`com.qualitest.file`；`CommonController` / `SysProfileController` 上传
- **前端**：`api/common/upload.js`
- **拥有的事实**：存储路径字符串（业务引用在 asset / API 测值 JSON 内）。

---

## 2. 交界区怎么读（多数是故意分层）

多处「看起来像重叠」的拆分，**大半是为了生命周期 / 通道解耦刻意做成这样的**，不是职责糊在一起。

读法：

- **故意拆开**：改 bug 时不要合并成一套；搞清各自边界即可。
- **共享核心 + 多入口**：入口可以多，**权威列 / 共享解析器**应只有一套；修行为时改核心，勿在某一入口旁路再写一份语义。
- **修时要盯**：权威仍清晰，但多写者或并发时容易「动 A 忘 B」。

### 2.1 故意拆开（低耦合，应保持）

| 主题 | 设计意图 | 各自真相 | 勿当成 |
|---|---|---|---|
| **鉴权分层** | 种子（作者期）≠ 项目 Profile（运行决策）≠ 请求级 `requestValue.auth`（本次测值）≠ 补头（运行期） | 运行 Profile → `test_project.auth_profiles`；请求策略 → 接口/节点各自 `requestValue.auth`；生效头 → `AuthHeaderResolver`（造流 / Run / 调试共用）。预制 `apis[]` **不是**第二本花名册 | 「同一份鉴权抄了四遍」 |
| **接口 / 画布双轨** | 模板是冷启动与作者态；Apply 后项目只认接口表与项目流 | 已 Apply → `test_project_api` + `test_flow.graphJson`；未 Apply → `test_project_template` 各 JSON 列；`canvasMode=template\|project` | 「接口有两套互相覆盖的权威库」 |
| **流 CRUD vs SSE** | 写库 REST 与外变更推送分 Controller，同 URL 前缀按方法拆 | 持久化 → `TestFlowServiceImpl`；Events 只推不写 | 「两个 Controller 抢写同一流」 |
| **插件配置分层** | zip 契约 / 全站包 / 项目挂载 / 环境绑定 / 节点 invoke 实参，层次不同 | 包契约 → zip + 安装快照；环境生效 config → 环境 binding；节点 → `graphJson` 内 args；启用与调用 → `PluginEnableService` + `PluginInvoker` | 「插件 config 散落无主」 |

### 2.2 共享核心 + 多入口（入口多是正常的）

| 主题 | 设计意图 | 权威 / 共享点 | 修 bug 时 |
|---|---|---|---|
| **调试台 vs 跑流 HTTP** | 组包（占位符、托管头、结构）与出站转发分离；跑流构建后仍走同一 forward | 出站 → `DebugHttpForwardServiceImpl`；鉴权合并 → `AuthHeaderResolver`（跑流在 Builder；调试在发送前） | 改「发出去长什么样」先查 Resolver / 共享模型，勿只在一侧加特例 |
| **素材：管理 API vs extract 落盘** | 人手 CRUD 与 Run 后回写同一列；extract 刻意不中断 Run | **`test_project.asset_variables`**；合并语义以 `TestProjectAssetSupport` 等为准 | 语义变更应对齐两写者；注意 extract 可不经 AssetService / 不广播 SSE |
| **AI / MCP 多入口改图与鉴权** | Web Staging、全自动直写、MCP 是**入口与确认 UX**差异，不是多套业务模型；MCP 工具范围由成员角色 `mcp:*` 决定 | 图 → `test_flow.graphJson`；鉴权 → `test_project.auth_profiles`；素材同上；MCP 门控 → `McpProjectGateResolver` | 改落盘改共享 upsert / Staging；改 MCP 能力改角色 perm，勿按入口各写一份 |

### 2.3 修时要盯（权威清晰，交界易踩）

| 主题 | 为何还要看 | 典型踩法 |
|---|---|---|
| **鉴权 Apply / remap** | 分层正确，但 Apply、雪花 id remap、托管头派生跨 I→C/F/H/J | 只改运行解析，忘了模板种子 / Apply 派生须与完整路径一致 |
| **HTTP 行为对齐** | 共享 forward，但调试 UI 带头与跑流 Builder 调用链不同 | 只修调试台或只修节点，另一侧表现不一致 |
| **素材双写并发** | 列唯一，写路径两条 | UI 整表编辑与 extract 落盘 last-write-wins；改合并语义漏一侧 |
| **AI 半自动 vs 全自动 vs MCP** | 图真相唯一，确认门槛不同 | 以为 MCP/`submit` 与 Staging ✓ 同一门禁；或旁路跳过成员角色 `mcp:*` |

---

## 3. 建议人工走读顺序

核心 → 依赖；与 §1 字母编号对应。

1. **C 测试项目** — `domain/TestProject`、`TestProjectController`、设置抽屉  
2. **D 成员 / 项目角色** — 与平台账号边界  
3. **E 环境** — baseUrl、并发/队列与插件总闸  
4. **F 接口资产 + G 导入** — 含 `api/` 包与导入 Controller  
5. **H 鉴权** — `project/auth/` + [project-summary.md §4](./project-summary.md)  
6. **J 素材 + U 文件** — `asset_variables` 与上传链路  
7. **I 项目模板** — Apply 如何复制到 C/F/H/J/L  
8. **L 测试流设计** — `GraphJson`、校验、`testFlow/` 前端  
9. **M 流引擎 + T 调试 HTTP** — `flow/` 与调试对齐点  
10. **N 运行中心 / 套件** — `runhub/`、套件表  
11. **P 插件** — 全局 / 挂载 / 流节点三角  
12. **O 开放入站** — 与 M 的 entry 策略  
13. **Q / R / S AI + MCP** — 工具层与 Staging 门禁  
14. **A 首页仪表盘** — 聚合是否重复扫描 F/M 健康逻辑  

单模块下沉时建议拉「表字段 ↔ Service ↔ 页面」三线；碰到多入口先对照 §2，分清故意分层还是共享核心。

---

## 4. 相关文档

| 文档 | 何时看 |
|---|---|
| [project-summary.md](./project-summary.md) | 核心对象、主链路、鉴权概念 |
| [project-template.md](./project-template.md) | 模板勾选 / 导入导出 / 另存 |
| [assets.md](./assets.md) | 素材库与测参文件 |
| [flow-variables-and-values.md](./flow-variables-and-values.md) | 跑流变量与 HTTP 测值 |
| [test-flow-nodes.md](./test-flow-nodes.md) | 节点与断言方言 |
| [flow-contract-2.0.md](./flow-contract-2.0.md) | 流契约 2.0 / Stage × CODE |
| [ai-staging.md](./ai-staging.md) | AI Diff / Staging |
| [mcp.md](./mcp.md) | MCP 能力与人话场景 |
| [platform-plugins.md](./platform-plugins.md) | 平台插件契约 |
| [platform-ops-exec-channel.md](./platform-ops-exec-channel.md) | 执行通道 |
| [faq.md](./faq.md) | 日常使用疑问 |
