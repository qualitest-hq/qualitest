# 接口与测值：数据结构（JSONC）

> **用途**：严格边界下，接口资产、项目级配置、`RequestValue` 形状与读写归属的落盘形态。共享配置 = 仅传参/响应声明；其余全是测值，调试台与节点各存各的，互不回落。  
> **节点壳**（`http` / `http-external` 的 `data`、`successCheck`、`extracts`、`retryUntil`、脚本）见 [test-flow-nodes.md](./test-flow-nodes.md)；占位符与测值语义见 [flow-variables-and-values.md](./flow-variables-and-values.md)。

**口径**

- 鉴权只在接口与节点各自的 `requestValue.auth`；业务码只在节点 `successCheck.bizCode`，`inherit` 只回落项目 `responseConvention`。
- `http` 节点缺少 `requestValue.auth` 或 `mode` 非法 → `TF_HTTP_AUTH_REQUIRED`。

---

## 1. 接口资产 `TestProjectApi`

```jsonc
{
  // ───────── 身份与元信息 ─────────
  "id": 1001,
  "testProjectId": 1,
  "apiGroupId": 7,
  "apiGroup": "auth",                     // 文字列副本；展示以 apiGroupId 对应分组表名为准，改分组名会回写
  "apiName": "登录",
  "apiPath": "/api/auth/login",
  "apiDescription": "",
  "protocolType": "HTTP",
  "apiStatus": "normal",                  // normal | deprecated
  "syncProtected": 0,                     // 1 = 插件/批量导入跳过本接口
  "lastSyncTime": "2026-03-26T00:00:00Z",

  // ───────── 【共享配置】仅传参/响应声明；节点弹窗可写回；跑流读 ─────────
  "requestConfig": {
    "method": "POST",
    "pathParams":   [{ "name": "id",           "type": "string",  "required": true,  "remark": "" }],
    "queryParams":  [{ "name": "page",         "type": "integer", "required": false, "remark": "" }],
    "headerParams": [{ "name": "X-Request-Id", "type": "string",  "required": false, "remark": "" }],
    "cookieParams": [{ "name": "SESSION",                         "required": false, "remark": "" }],
    "body": {
      "mode": "json",                     // none|json|form-data|x-www-form-urlencoded|text|xml|binary
      "json": { "schema": { /* JSON Schema；不含 example 值 */ } },
      "formData": [],                     // 只放声明行，不放 value
      "urlencoded": []
      // text / xml / binary 的内容不放这里，放测值 requestValue.body
    }
  },
  "responseConfig": {
    "expectedResponseKind": "json",       // json | xml | html | binary | any
    "responses": [
      { "id": "ok", "name": "成功", "httpStatus": 200, "contentType": "application/json", "schema": {} }
    ]
  },

  // ───────── 【调试台测值】只有调试台读写；节点与跑流都不读 ─────────
  "requestValue": {                       // 列 request_value；与节点 data.requestValue 同形
    "headers": { "X-Request-Id": "dbg-1" },
    "cookies": { "SESSION": "dbg-session" },
    "auth":    { "mode": "none" },        // 接口侧鉴权配置
    "query":   { "page": "1" },
    "path":    { "id": "42" },
    "body":    { "username": "admin", "password": "…" }   // 随 body.mode；text/xml/binary 也在此
  },
  "responseValue": {                      // 列 response_value；仅接口侧
    "examples": { "ok": { "code": 200, "data": {} } }     // 键 = responseConfig.responses[].id
  },
  "preRequestScript": "",                 // 仅调试台用；跑流不读
  "postRequestScript": ""
}
```

---

## 2. `requestValue.auth` 形态（接口与节点同形）

```jsonc
{ "mode": "none" }
{ "mode": "inherit", "authProfileId": "adminBearer" }
  // authProfileId 可省；省略则按项目 Profile 的 path 前缀命中
{ "mode": "override", "header": { "name": "Authorization", "valueTemplate": "Bearer {{flow.token}}" } }
```

- 合法 `mode` 只有 `none` | `inherit` | `override`（无 `profile`）。
- **http 节点必填** `requestValue.auth`；缺失或 mode 非法 → `TF_HTTP_AUTH_REQUIRED`。
- 公开接口（如登录）须显式写 `{ "mode": "none" }`。
- 调试台托管鉴权行取消勾选 → 只把 `mode` 改为 `none`，保留已有 `authProfileId` / `header`。

---

## 3. 项目级（不属于接口）

```jsonc
// test_project.auth_profiles — Profile JSON 数组；业务响应约定挂在每条端上
[
  {
    "id": "adminBearer",                  // 必填、全局不重复；Apply 从模板拷贝时新生成
    "name": "管理端 Bearer",               // 端名称
    "match": { "pathPrefix": ["/admin/"] }, // 路径前缀；禁止单独 "/"
    "headerName": "Authorization",        // 托管头名称
    "headerValueTemplate": "Bearer {{asset.adminAuth.token}}",
    "responseConvention": {               // 节点 bizCode.mode=inherit 时按路径命中的端回落
      "codePath": "code",                 // 业务码字段
      "successValues": [200],             // 成功业务码
      "messagePath": "msg",               // 消息字段
      "dataPath": "data"                  // 数据字段
    }
  }
]
```

模板种子包中的同形字段见 [project-template.md §1](./project-template.md)。

---

## 4. 测值对象 `RequestValue`（接口与节点同形）

```jsonc
// 接口 requestValue 与节点 data.requestValue 共用同一形状
{
  "headers": { "<Header名>": "<值或占位符>" },
  "cookies": { "<Cookie名>": "<值或占位符>" },
  "auth": {
    "mode": "none|inherit|override",
    "authProfileId": "…",                 // inherit 可选
    "header": { "name": "…", "valueTemplate": "…" }   // override 必填
  },
  "query": { "<参数名>": "<值>" },
  "path": { "<路径变量名>": "<值>" },
  "body": /* 随 requestConfig.body.mode：
             json → object/array；
             form-data / urlencoded → { 字段名: 值 }；
             text / xml / binary → string（binary 为本地路径） */
}
```

外联（`http-external`）只用 `headers` / `cookies` / `query` / `body`；normalize 剥掉 `path` / `auth`。

---

## 5. 谁读谁写

| 角色 | 读 | 写 |
|---|---|---|
| 调试台 | 接口 `requestConfig` / `responseConfig` | 接口 `requestValue`（含 `auth`）、`responseValue`、前后置脚本 |
| 节点弹窗 | 接口传参配置 + **节点自己的**测值（打开时不得带入接口 `requestValue`） | 传参配置写回接口；测值/脚本/`successCheck` 写节点 |
| 跑流 `http` | 接口传参配置；节点 `requestValue` / 脚本 / `successCheck` | —（`auth` 缺失报错；bizCode 只回落项目约定） |
| 跑流 `http-external` | 仅节点自己的数据 | —（不碰接口、不碰项目 Profile 托管头） |
| AI 造流 | 接口传参配置（若展示接口测值须标注「仅调试台用」） | 只写节点 `requestValue` / 脚本 / `successCheck`，且要写全 |
| 绑定接口 | — | **唯一一次**深拷贝：接口 `requestValue`（含 `auth`）与前后置脚本 → 节点 |
| 导入 | — | 传参配置与元信息；「需登录」写入接口 `requestValue.auth`（受 `syncProtected` 保护；更新仅 mode 变化才覆盖） |

**组包（http）** = `env.baseUrl` + 接口 `apiPath`/`method` + `requestConfig` 结构 + 节点 `requestValue`（无回落）+ 节点鉴权托管头 + **节点**脚本。

---

## 6. successCheck 与错误码

- 判定顺序：先 `status`，仅 2xx 通过后才判 `bizCode`；错误码 `TF_HTTP_STATUS` / `TF_BIZ_CODE`。
- `until` 轮询未满足用 `TF_UNTIL_FAILED`（可重试）；后置脚本断言失败用 `TF_ASSERT_FAILED`（不重试）。
- 非法 `mode` 抛 `TF_STEP_ERROR`，不静默回落。`bizCode.mode` 只允许 `inherit` / `off`。
- 调试台成功只表示 HTTP 层（通常 2xx）；跑流还会按节点 `successCheck` 判业务码。
- 节点字段级写法见 [test-flow-nodes.md](./test-flow-nodes.md) 的 HTTP 节点章节。

---

## 7. 接口资产不再有顶层 `headers` / `cookies`

接口表、详情、Web 保存、IDEA 导入项、模板预制口都**不再**出现顶层 `headers` / `cookies`。  
测值只认 `requestValue.headers` / `requestValue.cookies`；声明只认 `requestConfig.headerParams` / `cookieParams`。

- 导入包若仍带顶层 `headers` / `cookies`：不入库。测值只认 `requestValue`。  
- 节点 `data.requestValue.headers` / `cookies`、HTTP 报文头不属于本条，形状不变。
