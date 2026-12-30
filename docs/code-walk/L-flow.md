# L · 测试流设计与元数据

> 课表第 13 堂。流 CRUD、分组、图 JSON 持久化、校验、编辑租约、SSE。建议分两次：先列表和保存，再校验与租约。

## 过完应能回答

1. 图的权威在哪一列？保存如何防止两人互相覆盖？  
2. 保存时的校验和开跑时的校验是不是同一档？  
3. SSE 会不会写库？

## 拥有的事实

| 表 / 列 | 含义 |
|---|---|
| `test_flow.graph_json` | 图真相 |
| `test_flow.graph_revision` | 乐观锁 |
| `test_flow.api_health_*` | 接口健康回写，不拦保存 |
| `test_flow_group` | 目录树 |

图模型：[GraphJson.java](../../qualitest-system/src/main/java/com/qualitest/flow/model/GraphJson.java)（`nodes` / `edges` / `meta`）。场景测值在图内 `scenario-entry.data.scenarios`。

当前契约节点 type 见 [FlowNodeType.java](../../qualitest-system/src/main/java/com/qualitest/flow/model/FlowNodeType.java) 与前端 `KNOWN_NODE_TYPES`（含入口、返回、外联 HTTP、插件步骤）。协议入口形如 `{protocol}-entry`。

人手保存必须带基准 `graphRevision`，CAS 更新成功则 revision+1。AI / MCP 增量走另一条：行锁 + `updateTestFlowGraphIncrement`，不验客户端基准 revision。

编辑租约在 Redis，请求头 `X-Flow-Edit-Lease`。

[TestFlowEventsController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestFlowEventsController.java) 与流 Controller 同前缀 `/project/testFlow`，**只推不写**。分组 Controller 前缀是 `/project/testFlowGroup`。

保存地板：服务端 `validateGraphJsonForPersist` 主要保证可解析。结构问题、开放路由冲突可以先存上；开跑 `stage=run`、入站 `stage=ingress` 再硬拦。前端 [graphValidate.ts](../../qualitest-ui/apps/web/src/utils/flow/graphValidate.ts) 是落盘地板，业务校验以后端 `POST /validate` 为准。

## 走读路径

**必读**

1. [TestFlowController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestFlowController.java)
2. [TestFlowEventsController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestFlowEventsController.java)
3. [TestFlowServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestFlowServiceImpl.java)
4. [GraphJson.java](../../qualitest-system/src/main/java/com/qualitest/flow/model/GraphJson.java)
5. [FlowNodeType.java](../../qualitest-system/src/main/java/com/qualitest/flow/model/FlowNodeType.java)
6. [FlowGraphValidateService.java](../../qualitest-system/src/main/java/com/qualitest/flow/validate/FlowGraphValidateService.java)
7. [FlowEditLeaseService.java](../../qualitest-system/src/main/java/com/qualitest/flow/sync/FlowEditLeaseService.java)
8. [TestFlowMapper.xml](../../qualitest-system/src/main/resources/mapper/project/TestFlowMapper.xml)（CAS / Increment）
9. [FlowCanvasView.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/FlowCanvasView.vue)
10. [useFlowGraph.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useFlowGraph.ts)
11. [graphAdapter.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/graphAdapter.ts)
12. [graphValidate.ts](../../qualitest-ui/apps/web/src/utils/flow/graphValidate.ts)
13. [flowCanvasStore.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/stores/flowCanvasStore.ts)

**扫一眼**

- [TestFlowList.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/TestFlowList.vue)、[FlowCanvasLayout.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/FlowCanvasLayout.vue)
- [useFlowEditLease.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useFlowEditLease.ts)、[useFlowValidation.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useFlowValidation.ts)、[useExternalGraphSync.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useExternalGraphSync.ts)
- [GraphJsonValidator.java](../../qualitest-system/src/main/java/com/qualitest/flow/validate/GraphJsonValidator.java)（很大，按 stage 查规则即可）
- [FlowExternalChangePublisher.java](../../qualitest-system/src/main/java/com/qualitest/flow/sync/FlowExternalChangePublisher.java) / [FlowExternalChangeHub.java](../../qualitest-system/src/main/java/com/qualitest/flow/sync/FlowExternalChangeHub.java)
- [testFlow.ts](../../qualitest-ui/apps/web/src/api/project/testFlow.ts)、[testFlowEvents.ts](../../qualitest-ui/apps/web/src/api/project/testFlowEvents.ts)
- 路由：`/project/testProject/flows/:id`、`/project/testProject/flow/:projectId/:flowId`

**先跳过**

- 各节点属性面板 `panels/property/*`（改某一类节点时再打开）
- AI 造流（堂 Q）
- 仪表盘如何消费 `api_health_*`

## 主流程

**打开并保存**

1. 进画布，`GET /project/testFlow/{id}`，`fromGraphJson` 灌图，订阅 SSE。  
2. 编辑变脏，占编辑租约并心跳。  
3. 本地地板校验 + `POST /validate?stage=canvas`。  
4. 保存：[buildCanvasPersistGraph.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/utils/buildCanvasPersistGraph.ts) → `PUT /project/testFlow`，带 `graphJson`、`graphRevision`、租约头。  
5. Service 补默认值，CAS 写库，revision+1。  
6. `publishGraphCommitted`；回写接口健康。  
7. 他端 SSE 收到提交；本端有抑制窗口。  
8. 保存后再 `validate?stage=run`，提示「已存但不可跑」。

有未确认 Staging 时，保存路径会先处理提案（堂 Q）。

## 交界

- **M**：Run 读已保存图，开跑门禁 `stage=run`  
- **N**：套件项引用流 id + 入口/场景 id  
- **O**：`http-entry` 的 method/path 在图内；保存后路由索引失效  
- **Q / S**：Staging 确认或 MCP 写流，落的仍是 `graph_json`  
- **F / H / J / P**：节点绑接口、鉴权、素材、插件步骤

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 保存互相覆盖 | CAS、`graphRevision`、前端冲突处理 |
| 能保存但不能跑 | 分清 persist 地板与 `stage=run` |
| 租约抢不到 | Redis TTL 与心跳 |
| 新节点 type | 枚举 + 前端 `KNOWN_NODE_TYPES` + 校验；Handler 在堂 M |
| 分组筛选不对 | `prepareFlowGroupFilter` 是否展开子孙 |

## 减复杂度

- **留**：保存地板与开跑硬拦分档。  
  保存允许人先存一张还不能跑的图；开跑必须拦住非法图。合成一档，要么画布存不下草稿，要么能跑坏图。

- **留**：SSE 只推不写。  
  SSE 只告诉别人「图变了」。和保存合成一个入口，推送重试可能再次写库。

- **收**：人手 CAS 与 AI/MCP Increment 收成一种带版本的写图。  
  两条路写的是同一列 `graph_json`。修保存冲突时漏一条，就会出现画布保存是安全的、MCP 一写把别人的图盖掉。

- **拆**：[GraphJsonValidator.java](../../qualitest-system/src/main/java/com/qualitest/flow/validate/GraphJsonValidator.java) 把画布、保存、开跑、入站规则装在一类；[FlowCanvasLayout.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/FlowCanvasLayout.vue) 同时管布局、运行、权限、插件调色板；[TestFlowServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestFlowServiceImpl.java) 同时管改名、写图、校验、开放路由锁。打开后找不到该改哪。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.4、§2.2、§3。

## 对照文档

- [test-flow-nodes.md](../test-flow-nodes.md)  
- [flow-contract-2.0.md](../flow-contract-2.0.md)

## 自测

- [ ] 能走完打开 → 租约 → CAS 保存  
- [ ] 知道 SSE 不写库  
- [ ] 知道保存档和开跑档不是同一套拦截
