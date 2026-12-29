# MCP / AI 工具 I/O 与 SSE（JSONC）

> **用途**：跨端交换形状——MCP/`submit_*` 工具入参出参摘要、IDEA 导入对照、画布 SSE 事件。  
> **不是**：权限场景与人话规程（见 [mcp.md](./mcp.md)）；Staging 产品路径（见 [ai-staging.md](./ai-staging.md)）。  
> 完整工具 schema 以运行时 `tools/list` / Skill 为准；本文只钉**落库与回执**关键字段。

---

## 1. 写图单元 `submit_*`（示意）

Web 半自动：成功 → Staging；MCP / 全自动：成功即写库。节点 `data` 权威见 [test-flow-nodes.md](./test-flow-nodes.md)。

```jsonc
// submit_http_node（其它 submit_* 同构：op + 节点字段）
{
  "testFlowId": "1001",
  "op": "add",                          // add | update
  "id": "n_login",                      // 图内节点 id
  "name": "登录",
  "position": { "x": 120, "y": 80 },
  "data": { /* http 节点 data；须含 requestValue.auth */ }
}

// submit_edges：一批边
{
  "testFlowId": "1001",
  "edges": [
    { "op": "add", "id": "e1", "source": "n_entry", "target": "n_login", "sourceHandle": null }
  ]
}

// submit_delete
{
  "testFlowId": "1001",
  "kind": "node",                       // node | edge
  "id": "n_old"
}
```

典型回执：成功写库后可带 `graphRevision` / 缺失引用提示；MCP 占写锁时见 `lockHeldBy` + `hint`（细则 [mcp.md](./mcp.md) §3）。

---

## 2. Upsert（素材 / 鉴权 / 环境）

```jsonc
// upsert_asset_variables
{
  "items": [
    { "key": "adminAuth.username", "value": "admin", "remark": "管理端" }
  ]
}

// upsert_auth_profile（半自动：Web 提案；全自动/MCP：直写）
{
  "profile": {
    "id": "adminBearer",
    "name": "管理端 Bearer",
    "match": { "pathPrefix": ["/"] },
    "headerName": "Authorization",
    "headerValueTemplate": "Bearer {{asset.adminAuth.token}}",
    "responseConvention": { "codePath": "code", "successValues": [200], "messagePath": "msg", "dataPath": "data" }
  }
}

// upsert_project_env（摘要）
{
  "envName": "本地靶场",
  "baseUrl": "http://localhost:8801",
  "envVariables": { "k": "v" }
}
```

半自动提案落在助手 `result_meta_json`，形状见 [ai-staging.md §9](./ai-staging.md)。

---

## 3. `import_apis`（MCP）

```jsonc
{
  "items": [
    {
      "method": "POST",
      "path": "/login",
      "name": "管理端登录",
      "apiGroup": "auth",                 // 可选
      "description": "",                  // 可选
      "pathParams": [],
      "queryParams": [],
      "headerParams": [],
      "cookieParams": [],
      "bodyParams": [ /* 声明行 */ ],
      "bodyExample": { "username": "admin", "password": "…" },
      "responseSchemaSummary": {},
      "expectedResponseKind": "json",
      "authSuggestion": {                 // 必填；缺 mode 整批拒收
        "mode": "none"                    // none | inherit | override
        // inherit 可带 authProfileId；override 带 header
      }
    }
  ]
}
```

回执摘要：`created` / `updated` / `skipped` / `conflicts` + 各条 `testProjectApiId`。多余字段名按当前契约映射，不入库。

### 3.1 IDEA `ApiImportParams` 对照

| MCP `items[]` | IDEA `apiList[]` | 说明 |
| ---- | ---- | ---- |
| `method` + 拼进 `requestConfig` | `requestConfig` JSON 字符串（含 method） | MCP 由 mapper 组装 |
| `path` / `name` | `apiPath` / `apiName` | path 均规范化 |
| `authSuggestion` | `auth`（`ApiAuthConfig`） | 均须显式 mode |
| — | 顶层 `headers` / `cookies` | 接口表已无这两列；测值只写 `requestValue`（见 [http-config-and-values.md](./http-config-and-values.md)） |
| — | `requestValue` | 可选；headers/cookies/query/path/body/auth |
| `sourceSystem=mcp-agent` | `sourceSystem`（如 idea-plugin） | 标明来源 |
| — | `uploadType` | IDEA 入口策略；MCP 无 |

IDEA 包：`ApiImportParams` + `ApiImportItem`（`qualitest-system`）。

---

## 4. 跑流与失败现场

```jsonc
// run_test_flow
{
  "testFlowId": "1001",
  "testProjectEnvId": "1",              // 未绑环境不会自动选
  "entryNodeId": null,                  // 多入口时可指定
  "runScenarioId": null
}
// 回执：runId；画布靠 SSE runStarted + 轮询步骤

// get_run_failure（修失败）
{
  "testFlowId": "1001",
  "testFlowRunId": "99"                 // 可省则取最近失败
}
// 回执：失败步骤摘要（status/error/http/assert…）— 细节列见 [run-persistence.md](./run-persistence.md)
```

---

## 5. SSE / 外部变更事件

画布订阅 `GET /project/testFlow/{id}/events`；payload 见 `FlowExternalChangeEvent`。

```jsonc
// graphCommitted（MCP / 全自动 / 人手保存写图后）
{
  "type": "graphCommitted",
  "testFlowId": "1001",
  "source": "mcp",                      // mcp | web-autopilot | web-save | web-ui
  "updateTime": "2026-03-26T00:00:00Z",
  "graphRevision": 12,
  "changedNodeIds": ["n1"],
  "nodePatches": [ /* 可选节点片段 */ ],
  "edgePatches": [],
  "deletedNodeIds": [],
  "deletedEdgeIds": []
}

// runStarted
{
  "type": "runStarted",
  "testFlowId": "1001",
  "runId": "99",
  "source": "web-autopilot"
}

// 其它常用 type（字段按需）
// assetVariablesChanged — keys[]
// authProfilesChanged
// projectEnvsChanged
// flowMetaChanged / flowCreated / flowDeleted / projectDeleted
```

脏稿或 Staging 未清时前端**不**静默用他端图覆盖（见 [ai-staging.md](./ai-staging.md)）。
