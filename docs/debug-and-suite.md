# 调试组包与测试套件（JSONC）

> **用途**：调试台 Wire 拼装交换体、测试套件保存/跑批参数。  
> **交界**：调试台与跑流 HTTP 共用组包/出站思路，修行为对齐路径见 [business-modules.md](./business-modules.md) §2–§3。  
> 接口测值权威：[http-config-and-values.md](./http-config-and-values.md)。

---

## 1. 调试 WirePack

`POST /test/http-wire`（参数 `DebugHttpWirePackParams` → `DebugHttpWirePackResult`）。  
须带 `testProjectId`，服务端按该项目验 `api:view`。**不**在服务端替换 `{{…}}`；占位符留在 URL/头/正文里由浏览器侧再替换。json / urlencoded / text / xml 正文与跑流共用 `HttpBodyPacker`；form-data 文件与 binary 仍由浏览器组。

```jsonc
// 请求
{
  "testProjectId": 1,
  "baseUrl": "http://localhost:8801",
  "apiPath": "/api/order/{id}",
  "pathParams": [
    { "name": "id", "value": "42", "_enabled": true }
  ],
  "queryParams": [
    { "name": "page", "value": "1", "_enabled": true }
  ],
  "headers": {
    "X-Request-Id": "dbg-1"
  },
  "cookieRows": [
    { "name": "SESSION", "value": "{{asset.session}}", "_enabled": true }
  ],
  "method": "POST",
  "bodyMode": "json",
  "jsonBody": { "id": "{{asset.orderId}}" }
}

// 响应
{
  "fullUrl": "http://localhost:8801/api/order/42?page=1",
  "headers": {
    "X-Request-Id": "dbg-1",
    "Cookie": "SESSION={{asset.session}}",
    "Content-Type": "application/json"
  },
  "bodyRaw": "{\"id\":\"{{asset.orderId}}\"}",
  "bodyKind": "json"
}
```

跑流侧由 `HttpWirePacker` / `FlowHttpRequestBuilder` 组包后走同一 forward（`DebugHttpForwardServiceImpl`）；调试发送另有 forward 入参/出参（非本文展开）。

---

## 2. 测试套件保存

`TestSuiteSaveParams`：头 + 项**整表替换**。

```jsonc
{
  "testSuiteId": "10",                  // 更新时必填；新建可空
  "testProjectId": "1",
  "suiteName": "冒烟",
  "suiteDescription": "",
  "stopOnNonPass": true,                // 空则默认 true
  "items": [
    {
      "testFlowId": "1001",
      "entryNodeId": null,              // 多场景入口时可指定
      "runScenarioId": null,            // 空 = 默认场景
      "sortNum": 1
    }
  ]
}
```

---

## 3. 套件运行查询 / 列表 Params

列表与过滤常用 `TestSuiteRunParams`（非开跑 body 的全部字段）：

```jsonc
{
  "testSuiteRunId": "20",
  "testProjectId": "1",
  "testSuiteId": "10",
  "status": "passed",                   // 实现定义的跑批状态
  "delStatus": 0
}
```

开跑触发走套件 Run API（创建 `test_suite_run` + 逐项触发流 Run）；单项结果挂 `testFlowRunId`，步骤细节仍见 [run-persistence.md](./run-persistence.md)。
