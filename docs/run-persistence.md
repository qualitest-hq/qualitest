# Run 落盘：数据结构（JSONC）

> **用途**：一次测试流执行在库里的 JSON 列形状。  
> **表**：`test_flow_run`（`flow_snapshot` / `run_execution_state` / `out_summary` 等）· `test_flow_run_step`（`step_details`）。  
> **代码**：`StepResult` / `StepResultWriter` · `RunExecutionState` · `FlowRunContextPersistence` · `OutPayload`。  
> 节点配置见 [test-flow-nodes.md](./test-flow-nodes.md)；产品入口见 [project-summary.md §8](./project-summary.md)。

**分工**：步骤行的 `node_id` / `node_type` / `status` / `duration_ms` / `edge_id` 等是**索引列**；类型专属键只进 `step_details`。

---

## 1. `step_details`（业务步）

由 `StepResultWriter.toStepDetailsJson` 写出；空键省略。

```jsonc
{
  // HTTP 节点
  "http": {
    "method": "POST",
    "url": "http://localhost:8801/login",
    "requestHeaders": { /* … */ },
    "status": 200,
    "expectedMatch": true,
    "responseKind": "json",
    "bodyPreview": "{…}"           // 实现可截断
  },
  "extracts": [                    // HTTP extract 结果
    { "name": "asset.adminAuth.token", "ok": true, "value": "…" }
  ],

  // assert
  "assert": {
    "passed": true,
    "results": [ /* 各条比较结果 */ ]
  },

  // condition
  "branchTaken": { "branchId": "b1", "kind": "if" },

  // assign / input
  "assigns": [
    { "scope": "flow", "name": "token", "op": "set", "before": null, "after": "…" }
  ],

  // script
  "script": { "language": "js", "logs": [], "writes": [] },

  // subflow
  "subflow": {
    "subflowId": "…",
    "subflowName": "登录子流",
    "status": "passed",
    "childSteps": [ /* 内层步骤摘要 */ ]
  },

  // 节点前 checkpoint（业务节点 snapshotBefore）
  "snapshot": {
    "snapshotId": "…",
    "scope": "store",
    "tables": [],
    "label": "…",
    "provider": "qualitest.sut-db-archive-point",
    "status": "ok"
  },

  "flowAfter": { /* 本步结束后 flow 变量快照 */ },
  "error": { "code": "TF_HTTP_STATUS", "message": "…" }   // 失败时
}
```

### 1.1 审计步（非画布拖拽节点）

| `node_type` | `step_details` 要点 |
| ---- | ---- |
| `runConfig` | `scenarioLoaded`（scenarioId/name、env、inSeed…）+ 可选 `flowAfter` |
| `snapshot` | 同业务 `snapshot` 键；失败另有 `error` |
| `resumeDecision` | 常落在 `snapshot` 键：`decision` / `operator` / 脱敏 `inputs` |
| `pluginInvoke` | 键为 **`plugin`**（非 snapshot）：`pluginId` / `capability` / `source` / `stdoutSummary` |

```jsonc
// runConfig 示例
{
  "scenarioLoaded": {
    "scenarioId": "default",
    "scenarioName": "默认",
    "testProjectEnvId": "1",
    "inSeed": {},
    "envName": "本地靶场",
    "envSnapshot": { "baseUrl": "http://localhost:8801" }
  },
  "flowAfter": {}
}
```

步骤状态 code（索引列 `status`）：`passed` / `failed` / `paused` / `skipped`（续跑改写可见 `continued` 等实现态）。

---

## 2. `flow_snapshot`

列存**当前 `flow` 变量 Map**（`RunStatusUpdater` 在状态推进时写入 `JSON.toJSONString(ctx.getFlow())`）。  
与 `run_execution_state.context.flow` 相关但不替代暂停态整包上下文。

```jsonc
{
  "orderId": "1001",
  "token": "…"
}
```

---

## 3. `run_execution_state`（暂停续跑）

仅 Input 等待填表等暂停时写入；续跑读出。`pauseReason` 恒为 `await_input`。

```jsonc
{
  "nextStepIndex": 5,
  "currentNodeId": "n_input_1",
  "incomingEdgeId": "e3",
  "pauseReason": "await_input",
  "pauseNodeId": "n_input_1",
  "snapshotStack": [
    { "nodeId": "n_http_1", "snapshotId": "…" }   // SnapshotStackEntry
  ],
  "context": { /* 见 §3.1 */ }
}
```

### 3.1 `context`（`FlowRunContextPersistence`）

可恢复字段；**不**写 `deliverySink` / `parentContext`（恢复后由调用方重挂）。

```jsonc
{
  "env": { "baseUrl": "http://localhost:8801", /* envVariables… */ },
  "flow": { /* … */ },
  "in": { /* 入口 in */ },
  "out": { "status": 200, "headers": {}, "body": {} },
  "asset": { /* 素材投影 */ },
  "externalHttpPermitted": false,
  "pausePermitted": true,
  "testProjectId": 1,
  "testProjectEnvId": 1,
  "testFlowRunId": 99,
  "projectAuthProfiles": "[…]",          // 多端鉴权 JSON 数组字符串
  "subflowDepth": 0,
  "entryKind": "scenario",
  "entryNodeId": "n_entry",
  "trigger": "manual",
  "returnCount": 0,
  "delivered": false,
  "parentSubflowNodeId": null,
  "nodeOuts": { "<子流节点id>": { /* OutPayload map */ } },
  "lastResponse": {                      // HttpResponseSnapshot
    "status": 200,
    "headers": {},
    "body": {},
    "bodyText": "{…}",
    "durationMs": 12,
    "responseKind": "json",
    "expectedMatch": true
  },
  "nodeResponses": { "<nodeId>": { /* 同上 */ } }
}
```

---

## 4. `out_summary`

定稿出参摘要（`OutPayload` → Map）：`http-return` / `subflow-return` 或入口 `fallbackOut` / 平台默认包。

```jsonc
{
  "status": 200,                 // 可 null；写出前可补 200
  "headers": { "Content-Type": "application/json" },
  "body": { "ok": true }
}
```

另：`test_flow_run.graph_json_snapshot` 为开跑时整图快照（与设计期 `graph_json` 同形）；指纹见 `StepResultWriter.fingerprint`。
