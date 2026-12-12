# 项目模板

> **用途**：鉴权冷启动种子包（登录 / 探活 / 口令素材 / 可选登录流）如何勾选进项目、AI 生成、导入导出与另存。  
> English: [project-template.en.md](./project-template.en.md)  
> Schema / 样例：[project-template/](./project-template/) · AI 提示词：`qualitest-system/.../project-template/AI_PROMPT.md`  
> 接口与测值同形见 [http-config-and-values.md](./http-config-and-values.md)；节点方言见 [test-flow-nodes.md](./test-flow-nodes.md)。

一行模板 = **一端**（`authProfiles` 恰好 1 条）。只收鉴权相关口，全量业务 API 走 IDEA / MCP `import_apis` / Web 接口库。平台插件须在项目插件页另行挂载。

业务载荷与项目同形；不写项目主键、`testProjectId`、`delStatus`、流分组 id 等生命周期字段。

---

## 1. 数据结构（JSONC）

### 1.1 模板包外壳（导入 / 导出 / 库列同形）

```jsonc
{
  "formatVersion": 1,                     // 包版本
  "templateName": "Demo Bearer",          // 必填
  "remark": null,
  "enableStatus": 1,
  "sortNum": 0,

  // 与项目 test_project.auth_profiles[] 决策字段同形；入库强制 length=1
  "authProfiles": [
    {
      "name": "Demo Bearer",              // 端名称；可与 templateName 相同
      "match": { "pathPrefix": ["/api/"] }, // 禁止单独 "/"
      "headerName": "Authorization",      // 托管头名称；可暂空，由登录流 / credential 补全
      "headerValueTemplate": "Bearer {{asset.adminAuth.token}}",
      "responseConvention": {             // 业务响应约定；Apply 原样带入项目端
        "codePath": "code",
        "successValues": [200],
        "messagePath": "msg",
        "dataPath": "data"
      },
      // 可选捷径：仅当托管头缺省时展开；不落项目 auth_profiles
      "credential": {
        "asset": "adminAuth",
        "extract": "$.token"              // 或 { "from": "body", "expr": "$.token" }
      }
    }
  ],

  "templateApis": [ /* §1.2 · 至少一条 */ ],
  "templateAssets": [ /* §1.3 · 可 [] */ ],
  "templateEnvs": [ /* §1.3 · 可 []；Apply 只用第一条 */ ],
  "templateFlows": [ /* §1.3 · 可 [] */ ],
  "templatePrompts": [ /* §1.3 · 可 [] */ ]
}
```

| 字段 | 缺省 |
|---|---|
| `templateAssets` / `templateEnvs` / `templateFlows` / `templatePrompts` | `[]` |
| `authProfiles` | 必填且恰好 1 条 |
| `authProfiles[0].responseConvention` | 可省略；Apply / normalize 补缺省四字段 |
| `authProfiles[0].headerName` / `headerValueTemplate` | 可暂空：登录流 extracts → `credential`；仍不全则拒收 |
| `formatVersion` | 建议写 `1` |

托管头取值顺序（Apply）：已写完整头模板 → 登录流 extracts 派生 → `credential` 捷径 → 仍不全则拒收。

### 1.2 预制接口 `templateApis[]`

与项目接口业务字段同形；鉴权只写 `requestValue.auth`（须含 `mode`）。

**冷启动最小写法：**

```jsonc
{
  "apiName": "登录",
  "apiPath": "/login",
  "apiGroup": "管理端.系统.登录",          // 空则落入「默认分组」
  "requestConfig": { "method": "POST", "body": { "mode": "json" } },
  "requestValue": {
    "body": {
      "username": "{{asset.adminAuth.username}}",
      "password": "{{asset.adminAuth.password}}"
    },
    "auth": { "mode": "none" }            // 登录口通常 none；探活 / 业务口 inherit
  },
  "syncProtected": 1                      // 1 = 批量导入跳过本口
}
```

**管理端 / 另存常见完整写法：**

```jsonc
{
  "testProjectApiId": "1987654321098765432", // 作者期合成雪花字符串；Apply 时 remap 为项目 Long
  "apiName": "登录",
  "apiPath": "/login",
  "apiGroup": "管理端.系统.登录",
  "protocolType": "http",
  "apiStatus": "normal",
  "apiDescription": "",
  "requestConfig": {
    "method": "POST",
    "queryParams": [],
    "pathParams": [],
    "headerParams": [],
    "cookieParams": [],
    "body": { "mode": "json", "json": { "schema": { "type": "object" } } }
  },
  "responseConfig": {
    "responses": [{ "id": "ok", "httpStatus": 200 }]
  },
  "requestValue": {
    "headers": {},
    "cookies": {},
    "query": {},
    "path": {},
    "body": {
      "username": "{{asset.adminAuth.username}}",
      "password": "{{asset.adminAuth.password}}"
    },
    "auth": { "mode": "none" }
  },
  "responseValue": {
    "examples": { "ok": { "code": 200, "token": "…" } }
  },
  "syncProtected": 1,
  "preRequestScript": null,
  "postRequestScript": null
}
```

`requestValue.auth` 三态（与画布 / 项目接口同形）：

```jsonc
{ "mode": "none" }
{ "mode": "inherit" }                    // authProfileId 可省 → 按 path 前缀命中端
{ "mode": "inherit", "authProfileId": "…" }
{ "mode": "override", "header": { "name": "Authorization", "valueTemplate": "Bearer {{flow.token}}" } }
```

### 1.3 素材 / 环境 / 流 / 提示词

```jsonc
// templateAssets — 与项目素材条目同形
[
  {
    "key": "adminAuth",
    "value": { "username": "admin", "password": "admin123" },
    "remark": ""
  }
]

// templateEnvs — 与 TestProjectEnv 业务字段同形（不拷环境主键）
[
  {
    "envName": "默认环境",
    "envUrl": "http://127.0.0.1:8801",
    "envVariables": [
      { "key": "clientId", "value": "demo", "remark": "" }
    ]
  }
]

// templateFlows — 与 TestFlow 核心业务字段同形（不拷流 id / 分组）
[
  {
    "flowName": "管理端登录",
    "description": "探活再登录",
    "graphJson": { "nodes": [], "edges": [] }
  }
]

// templatePrompts — 与 AiPromptTemplate 业务字段同形（无平台 id / templateScope）
[
  {
    "templateTitle": "造登录流",
    "templateDescription": "可选副文案",
    "templateContent": "……",
    "sessionScene": "test_flow_design",
    "sortNum": 0,
    "remark": null
  }
]
```

### 1.4 预制登录流 HTTP 节点（与正式 `http` 同形）

`templateFlows[].graphJson` 内 `type=http` 与项目画布同一套节点方言；`testProjectApiId` 为作者期合成雪花，Apply 时 remap。

```jsonc
{
  "id": "login_http",
  "type": "http",
  "name": "登录",
  "position": { "x": 680, "y": 440 },
  "data": {
    "testProjectApiId": "1987654321098765432",
    "requestValue": {
      "headers": {},
      "cookies": {},
      "query": {},
      "path": {},
      "body": {
        "username": "{{asset.adminAuth.username}}",
        "password": "{{asset.adminAuth.password}}"
      },
      "auth": { "mode": "none" }
    },
    "preRequestScript": "",
    "postRequestScript": "",
    "successCheck": {
      "status": { "mode": "2xx" },
      "bizCode": { "mode": "inherit" }
    },
    "timeoutMs": 30000,
    "extracts": [
      { "from": "body", "expr": "$.token", "name": "asset.adminAuth.token" }
    ],
    "extractsOnFailure": "skip",
    "retryUntil": { "maxAttempts": 1, "intervalMs": 1000 }
  }
}
```

探活节点通常：`auth.mode=inherit`，`successCheck.status` 白名单 `200/401/403`，`bizCode.mode=off`。

### 1.5 冷启动稀疏整例

```jsonc
{
  "templateName": "Demo Bearer",
  "authProfiles": [
    {
      "name": "Demo Bearer",
      "match": { "pathPrefix": ["/api/"] },
      "headerName": "Authorization",
      "headerValueTemplate": "Bearer {{asset.adminAuth.token}}",
      "responseConvention": {
        "codePath": "code",
        "successValues": [200],
        "messagePath": "msg",
        "dataPath": "data"
      }
    }
  ],
  "templateApis": [
    {
      "apiName": "登录",
      "apiPath": "/login",
      "requestConfig": { "method": "POST", "body": { "mode": "json" } },
      "requestValue": {
        "body": {
          "username": "{{asset.adminAuth.username}}",
          "password": "{{asset.adminAuth.password}}"
        },
        "auth": { "mode": "none" }
      },
      "syncProtected": 1
    },
    {
      "apiName": "获取用户信息",
      "apiPath": "/getInfo",
      "requestConfig": { "method": "GET" },
      "requestValue": { "auth": { "mode": "inherit" } },
      "syncProtected": 1
    }
  ],
  "templateAssets": [
    { "key": "adminAuth", "value": { "username": "admin", "password": "admin123" } }
  ],
  "templateEnvs": [
    { "envName": "默认环境", "envUrl": "http://127.0.0.1:8801", "envVariables": [] }
  ],
  "templateFlows": [],
  "templatePrompts": []
}
```

### 1.6 Apply 后项目侧

```jsonc
// test_project.auth_profiles — 从模板 authProfiles 带入；id 新生成
[
  {
    "id": "…",
    "name": "Demo Bearer",
    "match": { "pathPrefix": ["/api/"] },
    "headerName": "Authorization",
    "headerValueTemplate": "Bearer {{asset.adminAuth.token}}",
    "responseConvention": {
      "codePath": "code",
      "successValues": [200],
      "messagePath": "msg",
      "dataPath": "data"
    }
  }
]

// test_project_api 行（登录口）
{
  "testProjectApiId": 2001,
  "apiPath": "/login",
  "requestValue": {
    "body": { "username": "{{asset.adminAuth.username}}", "password": "…" },
    "auth": { "mode": "none" }
  }
}
```

项目多端配置形状亦见 [http-config-and-values.md §3](./http-config-and-values.md)。

---

## 2. 日常用法

### 2.1 新建项目勾模板

1. 新建测试项目时**至少勾一套**（双端商城建议「管理端 Bearer」+「客户端 Bearer」）。
2. 核对环境 `baseUrl`（联调 demo 一般为 `http://localhost:8801`）。
3. 预制登录流带场景入口与子流入口；业务 API 再经插件 / MCP / Web 入库。

存量项目：项目设置 →「从项目模板添加」。**同名端整份跳过**。

### 2.2 管理页

菜单「项目模板」：列表、启用、克隆、编辑抽屉。预制接口 / 素材 / 环境可维护；**预制测试流仅查看画布**（流图只读；节点弹窗可写回接口共享结构，节点测值不落盘）。改登录流请在项目画布改完后另存。内置行只读，改内容请先克隆。

---

## 3. 导入 / 导出

入口：项目模板列表 → **导入** / 行内 **导出**。

1. **复制提示词** → AI 按目标系统生成模板包 JSON（多端多份用 `---` 分隔；须写出 `templateAssets` 演示账号）。
2. 粘贴 / 上传 → 预览校验 → 确认导入（可同名覆盖）。契约外字段名整批拒收。
3. 需要登录流：跑通项目后另存，或导入已含 `templateFlows` 的包。
4. 测试项目勾选 Apply。

契约：[`project-template.schema.json`](./project-template/project-template.schema.json)；样例：[`examples/full-pack.example.json`](./project-template/examples/full-pack.example.json)。

---

## 4. 另存为项目模板

入口：测试项目 → **项目设置** → **另存为项目模板**。

| 项 | 规则 |
|------|------|
| 主轴 | 勾选的**测试流** |
| 必带 | 流图关联的接口与素材 |
| 可追加 | 其余接口、素材、首环境、提示词 |
| 端 | 来源端写成 `authProfiles` 唯一条目 |
| 注意 | 口令等素材**明文**写入；同名可覆盖 |

---

## 5. 边界

| 要做的事 | 走哪里 |
|----------|--------|
| 冷启动鉴权口 / 素材 | 复制提示词 → 模板包 JSON → 导入 |
| 带上预制登录流 | 跑通后另存（或导入含 flows 的包） |
| 改登录流 | 项目画布改流后再另存 |
| 业务 API 同步 | IDEA / MCP `import_apis` / 接口库 |
| 只读勘察 / 写流 | [MCP](./mcp.md)（**不写**模板） |

素材引用见 [assets.md](./assets.md)。
