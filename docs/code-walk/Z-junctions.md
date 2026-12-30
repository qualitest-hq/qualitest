# Z · 交界复查

> 课表最后一堂。各模块过完后，用本页核对「改 A 会不会漏 B」。原则原文见 [business-modules.md](../business-modules.md) §2–§4。

走读时记住三句话：

- 生命周期不同的东西保持分层，不要合并成一套实现。  
- 入口可以多，权威列和共享解析器只留一套。  
- 改交界先改权威点，再把每个写者或入口对一遍。

---

## 1. 故意分层（保持拆开）

| 主题 | 各层真相 | 走读落点 |
|---|---|---|
| 鉴权 | 模板种子 ≠ 项目 Profile ≠ 请求 `requestValue.auth` ≠ 运行期补头 | [I](./I-template.md) [H](./H-auth.md) [F](./F-api.md) [M](./M-run.md) |
| 接口 / 画布双轨 | 未 Apply 看模板 JSON；已 Apply 看 `test_project_api` + `test_flow.graph_json` | [I](./I-template.md) [F](./F-api.md) [L](./L-flow.md) |
| 流 CRUD vs SSE | 写库在 [TestFlowServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestFlowServiceImpl.java)；Events 只推 | [L](./L-flow.md) |
| 插件配置 | 包说明书 / 全站登记 / 项目挂载 / 环境绑定 / 节点实参 | [P](./P-plugin.md) |

---

## 2. 共享核心 + 多入口

| 主题 | 权威 | 入口 | 改的时候 |
|---|---|---|---|
| 调试 vs 跑流 HTTP | [AuthHeaderResolver.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/AuthHeaderResolver.java) + [HttpWirePacker.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/HttpWirePacker.java) + [DebugHttpForwardServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/api/service/impl/DebugHttpForwardServiceImpl.java) | 调试台；HTTP 节点 | 先改共享组包/补头，再对调试发送链和 Builder |
| 素材 | `test_project.asset_variables` | 素材页；跑流 extract；模板种子；AI/MCP | 先改 [AssetLibraryMergeSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/AssetLibraryMergeSupport.java) 策略，再对每个写者 |
| 改图 | `test_flow.graph_json` | 画布保存；Staging 确认后保存；全自动；MCP | 落盘走流 Service；确认门槛按入口区分 |
| 改鉴权列 | `test_project.auth_profiles` | 设置页；模板 Apply；AI/MCP upsert | 合并策略分别是整表替换、按名跳过、按 id 合并 |
| MCP 项目权限 | 成员角色 `mcp:*`，经 `hasPerm` | Token 只证明身份 | 改 [McpProjectGateResolver.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpProjectGateResolver.java) 与角色页，不要做第二套开关 |

---

## 3. 修时要盯

| 主题 | 典型漏法 | 对着看 |
|---|---|---|
| 鉴权 Apply / remap | 只改运行解析，模板种子或 apiId 替换没跟上 | I → C/H/F/J |
| HTTP 两侧表现 | 只修调试台或只修节点 | T 与 M，共享 Resolver / Packer |
| 素材双写 | 页面整段替换与 extract 浅合并互相覆盖 | J 与 M |
| AI 半自动 vs 全自动 vs MCP | 把 ✓、全自动写库、MCP submit 当成同一门禁 | Q 与 S |
| 结构 / 测值分仓 | 详情 overlay 的结果被当成落库形状；跑流误读接口行测值 | F、T、M |
| 前后端同语义 | 只改一端的校验、比较、赋值、提取、overlay | 下表 |

运行与落库以后端为准。下列语义两端都有实现，改规则时一起动：

| 语义 | 后端 | 前端 |
|---|---|---|
| 图业务校验 | [flow/validate/](../../qualitest-system/src/main/java/com/qualitest/flow/validate) | [graphValidate.ts](../../qualitest-ui/apps/web/src/utils/flow/graphValidate.ts)（前端仅落盘地板） |
| 断言比较 | [CompareRuleEvaluator.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/CompareRuleEvaluator.java) | [compareRule.ts](../../qualitest-ui/apps/web/src/utils/flow/compareRule.ts) |
| 赋值 | [AssignNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/AssignNodeHandler.java) | [assign.ts](../../qualitest-ui/apps/web/src/utils/flow/assign.ts) |
| 变量提取 | [ExtractApplicator.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/ExtractApplicator.java) | [extract.ts](../../qualitest-ui/apps/web/src/utils/flow/extract.ts) |
| 测值叠结构 | [TestProjectApiEffectiveConfigResolver.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectApiEffectiveConfigResolver.java) | [applyRequestValueToStructure.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/applyRequestValueToStructure.js) |
| 节点默认 data | 契约默认 / Handler | [flowContractDefaults.ts](../../qualitest-ui/apps/web/src/utils/flow/flowContractDefaults.ts) |
| 客户端节点 id | 雪花 | [snowflakeId.ts](../../qualitest-ui/apps/web/src/utils/flow/snowflakeId.ts) |
| 快照跑前门禁 | 跑流校验 | [snapshotPreRunValidate.ts](../../qualitest-ui/apps/web/src/utils/flow/snapshotPreRunValidate.ts) |
| 插件 palette | [PluginPaletteNode.java](../../qualitest-system/src/main/java/com/qualitest/plugin/manifest/PluginPaletteNode.java) 等 | [paletteUi.js](../../qualitest-ui/apps/web/src/utils/plugin/paletteUi.js) |

流夹具：[flow/](../../qualitest-system/src/test/resources/flow)（前端 `@flow-fixtures`）。

---

## 4. 权威速查

| 事实 | 权威 |
|---|---|
| 项目策略 | `test_project` 上 C 的列 |
| 项目权限 | `test_project_member_role_perm` |
| 默认环境 / Token | `test_project_user_setting` |
| 环境 URL / 变量 / 还原总闸 | `test_project_env` |
| 接口结构与调试测值 | `test_project_api` |
| 鉴权 Profile | `test_project.auth_profiles` |
| 素材 | `test_project.asset_variables` |
| 流图 | `test_flow.graph_json` |
| 一次执行 | `test_flow_run` + `test_flow_run_step` |
| 开放路由 | 图内 `http-entry` + 进程索引 |
| 环境串行槽 | Redis [EnvRunConcurrencyService.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunConcurrencyService.java) |
| 插件是否可用 | [PluginEnableService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/enable/PluginEnableService.java) |
| LLM 调用 | `ai_llm_model` resolve → 厂商密钥 |
| Staging | 前端提案；库中仍以保存后的图为准 |

交界看清之后，再读 [Y-simplify.md](./Y-simplify.md)：分层留下，重复收口，大文件拆开。每一条都写了原因。之后改某个功能，从对应模块文的「维护时先查」进代码。
