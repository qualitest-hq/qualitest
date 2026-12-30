# M · 流执行引擎

> 课表第 14 堂。触发 Run、逐步落库、占位符、各节点 Handler、快照。建议分两次：先触发与落库，再 HTTP 节点与 Handler。

## 过完应能回答

1. 画布点运行时，执行的是未保存草稿还是库里的图？  
2. 详情为什么能边跑边看步骤？  
3. 环境忙时，`trigger` 会不会先插入 `test_flow_run`？

## 拥有的事实

| 表 / 对象 | 含义 |
|---|---|
| `test_flow_run` | 一次执行；开跑时固化 `graph_json_snapshot` |
| `test_flow_run_step` | 逐步短事务插入；`step_details` 为步骤 JSON |
| [FlowRunContext.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/FlowRunContext.java) | 运行时变量（env / flow / asset / in / out），暂停时写入 `run_execution_state` |

虚拟步骤类型包括 `runConfig`、`snapshot`、`resumeDecision`、`pluginInvoke`。形状见 [run-persistence.md](../run-persistence.md)。

节点：[NodeHandlerRegistry.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/NodeHandlerRegistry.java) 按 type 找 Handler。入口类走 [EntryNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/EntryNodeHandler.java)，两种 return 走 [ReturnNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/ReturnNodeHandler.java)。

HTTP 出站：[FlowHttpRequestBuilder.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/FlowHttpRequestBuilder.java) 组包（含鉴权 Resolver）→ 共享 [DebugHttpForwardServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/api/service/impl/DebugHttpForwardServiceImpl.java)。extract 成功后 [AssetExtractPersistService.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/AssetExtractPersistService.java) / [EnvExtractPersistService.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/EnvExtractPersistService.java) 回写项目列，失败不中断 Run。

环境串行时抢不到槽：请求进入 Redis 队列，**先不写** Run 行，返回 `queued`。

终态必须经 [RunStatusUpdater.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/RunStatusUpdater.java)，才能释放环境槽。

## 走读路径

**必读**

1. [TestFlowRunController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestFlowRunController.java)
2. [TestFlowExecutionServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestFlowExecutionServiceImpl.java)
3. [TestFlowExecutor.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/TestFlowExecutor.java)
4. [FlowGraphRunner.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/FlowGraphRunner.java)
5. [NodeHandlerRegistry.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/NodeHandlerRegistry.java)
6. [FlowRunContext.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/FlowRunContext.java)
7. [FlowRunContextBuilder.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/FlowRunContextBuilder.java)
8. [FlowHttpRequestBuilder.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/FlowHttpRequestBuilder.java)
9. [StepResultWriter.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/StepResultWriter.java)
10. [RunPersistenceService.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/RunPersistenceService.java)
11. [RunStatusUpdater.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/RunStatusUpdater.java)
12. [useFlowScenarioRun.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useFlowScenarioRun.ts)
13. [RunDetailPanel.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/panels/RunDetailPanel.vue)

**扫一眼**

- [flow/node/impl/](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl)（先看 [HttpNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/HttpNodeHandler.java) 与 [AbstractHttpStepHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/AbstractHttpStepHandler.java)）
- [SnapshotPreExecuteHookFactory.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/SnapshotPreExecuteHookFactory.java)、[SnapshotCheckpointService.java](../../qualitest-system/src/main/java/com/qualitest/flow/snapshot/SnapshotCheckpointService.java)
- [ExtractApplicator.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/ExtractApplicator.java)、[CompareRuleEvaluator.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/CompareRuleEvaluator.java)（前端有同语义实现，见 business-modules §4）
- [ParsedGraphCache.java](../../qualitest-system/src/main/java/com/qualitest/flow/cache/ParsedGraphCache.java)、[FlowRunReadinessGate.java](../../qualitest-system/src/main/java/com/qualitest/flow/validate/FlowRunReadinessGate.java)
- [followActiveRun.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/followActiveRun.ts)、[waitQueuedRun.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/waitQueuedRun.ts)
- 前端节点 type：[nodeTypes.ts](../../qualitest-ui/apps/web/src/utils/flow/nodeTypes.ts)

**先跳过**

- Handler 单测
- 调试台发送编排（堂 T）
- 插件 invoke 细节（堂 P）

**主要 HTTP**（前缀 `/project/testFlowRun`）：列表、详情、HTML 报告、`POST /trigger`、`/triggerBatch`、`/{id}/resume`、删除。运行中心接口在堂 N。

## 主流程

**画布跑场景**

1. 选场景入口和场景；脏图先保存。  
2. 快照/插件预检 + 后端 `stage=run` 拦截。  
3. `POST /project/testFlowRun/trigger`。  
4. 若 `queued`，轮询队列项直到拿到 `runId`。  
5. Service 装配上下文，插入 `test_flow_run`（`running` + 图快照），线程池执行。  
6. 先落 `runConfig` 步；插件 prepare 可再落审计步。  
7. Runner 逐节点执行；每步立刻 `insertStep`。  
8. 前端轮询详情，画布高亮当前步。暂停则走 resume。  
9. 终态写 `flow_snapshot` / `out_summary`，释放环境槽。

开跑读的是库中图。[useFlowScenarioRun.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useFlowScenarioRun.ts) 在脏图时会先保存。

## 交界

- **L**：图权威与开跑校验  
- **N**：套件以 `triggerType=suite` 调用同一 `triggerRun`；环境槽共享  
- **O**：入站自己写 Run（`triggerType=http`），不走环境排队槽  
- **E / C**：环境 URL、`allow_pause`、并发模式  
- **H / J**：补头、extract 落盘  
- **P**：插件节点与 Run 钩子  
- **S**：MCP 跑流

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 点了运行没记录 | 是否 queued；开跑校验是否失败 |
| 步骤详情字段 | [StepResultWriter.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/StepResultWriter.java) + `step_details` |
| 新节点 | 枚举 + Handler + Registry + 前端 type + 校验 |
| HTTP 行为 | Builder 与共享 forward / Resolver |
| 跑完环境一直锁着 | 终态是否经过 [RunStatusUpdater.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/RunStatusUpdater.java) |

## 减复杂度

- **留**：触发编排与逐步执行分开。  
  trigger 回答占槽、排队、建 Run；Executor 回答这一步做什么。合成后，排队逻辑会缠进每个 Handler。

- **留**：步骤短事务落库。  
  步骤立刻提交，跑到一半也能看详情。整次 Run 一个大事务，中途失败会把已完成步骤滚没。

- **收**：HTTP 出站与调试共用 Packer / Resolver / forward，差异用参数表达。  
  入站自己写 Run。评估能否复用同一套触发准备，避免再复制 Runner，否则暂停、占槽、步骤落库会有第二套。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.6。

## 对照文档

- [run-persistence.md](../run-persistence.md)  
- [flow-variables-and-values.md](../flow-variables-and-values.md)  
- [test-flow-nodes.md](../test-flow-nodes.md)

## 自测

- [ ] 能区分 trigger 编排与 Executor 逐步执行  
- [ ] 知道步骤是短事务立刻提交  
- [ ] 知道 queued 时还没有 Run 行
