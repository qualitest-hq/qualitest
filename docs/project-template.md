# 项目模板

> **用途**：鉴权冷启动种子包（登录 / 探活 / 口令素材 / 可选登录流）如何勾选进项目、AI 生成、导入导出与另存。  
> English: [project-template.en.md](./project-template.en.md)  
> Schema / 样例：[project-template/](./project-template/) · AI 提示词：`qualitest-system/.../project-template/AI_PROMPT.md`  
> 接口与测值同形见 [http-config-and-values.md](./http-config-and-values.md)；节点方言见 [test-flow-nodes.md](./test-flow-nodes.md)。

一份模板可含 **多端**（`authProfiles` 至少 1 条）。只收鉴权相关口，全量业务 API 走 IDEA / MCP `import_apis` / Web 接口库。  
可选 `templatePluginMounts` 种子**项目级插件挂载**（`pluginId` + `mountJson`）；**不**安装插件包、**不**写环境启用。装包仍走「平台配置 → 插件管理」；环境启用仍在环境「平台插件」。

业务载荷与项目同形；不写项目主键、`testProjectId`、`delStatus`、流分组 id 等生命周期字段。

---

## 1. 数据结构（JSONC）

### 1.1 模板包外壳（导入 / 导出 / 库列同形）

```jsonc
{
  "templateName": "Demo Bearer",          // 必填
  "remark": null,
  "enableStatus": 1,
  "sortNum": 0,

  // 与项目 test_project.auth_profiles[] 决策字段同形；至少 1 条，多端写多条
  "authProfiles": [
    {
      "name": "管理端 Bearer",            // 端名称；多端时必填且互异
      "match": { "pathPrefix": ["/system/", "/web/"] }, // 禁止单独 "/"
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
  "templatePluginMounts": [ /* §1.3 插件挂载 · 可 [] */ ]
}
```

| 字段 | 缺省 |
|---|---|
| `templateAssets` / `templateEnvs` / `templateFlows` / `templatePluginMounts` | `[]` |
| `authProfiles` | 必填且至少 1 条 |
| `authProfiles[].responseConvention` | 可省略；Apply / normalize 补缺省四字段 |
| `authProfiles[].headerName` / `headerValueTemplate` | 可暂空：该条 `credential` → 按 asset 对齐登录流 extracts；仍不全则拒收 |

托管头取值顺序（Apply，按条）：已写完整头模板 → 该条 `credential` 捷径 → 按 `credential.asset` 从登录流 extracts 派生（单端无 asset 时回落首条）→ 仍不全则拒收。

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

### 1.3 素材 / 环境 / 流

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

// templatePluginMounts — 只种子项目挂载；不装包、不写环境启用
[
  {
    "pluginId": "qualitest.sut-db-archive-point",
    "mountJson": { "bindAlias": "demo-mall" }
  }
]
```

| Apply 行为 | 说明 |
|---|---|
| 已有未软删同 `pluginId` | 整条跳过（不覆盖） |
| 包未登记 | 仍写挂载行 + warning；**不**触发装包 |
| 包已登记但 `mountJson` 不合格 | warning 并跳过该条 |
| 环境启用 | **不**自动开启 |

| 卸包后 | 说明 |
|---|---|
| 项目挂载 / 绑定 / 流图 | 按现有卸包逻辑软删 / 清理 |
| 项目模板 `templatePluginMounts` | **不级联清理**；编辑页可标「包未登记」 |
| 再 Apply / 重装同 `pluginId` | 可重新插入挂载；模板种子无需改 |

另存若勾选含 `pluginAction` 的流：图内插件步骤会进 `templateFlows`（只 remap 接口 id，**不剥**插件节点）；他机 Apply 后节点可能灰显。完整清扫矩阵与缺口见 [plugin-system-gaps.md §3](./plugin-system-gaps.md)。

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
  "templateFlows": []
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

1. 新建测试项目时**至少勾一套**（双端商城勾「商城双端 Bearer」一套即可）。
2. 核对环境 `baseUrl`（联调 demo 一般为 `http://localhost:8801`）。
3. 预制登录流带场景入口与子流入口；业务 API 再经插件 / MCP / Web 入库。

存量项目：项目设置 →「从项目模板添加」。**同名端按 Profile 名逐条跳过**（一模板多端时未同名的端仍会追加）。

### 2.2 管理页

菜单「项目模板」：列表、启用、克隆、编辑抽屉。预制接口 / 素材 / 环境 / 插件挂载可维护；**预制测试流仅查看画布**（流图只读；节点弹窗可写回接口共享结构，节点测值不落盘）。改登录流请在项目画布改完后另存。种子模板与自定义模板同等可改可删。

---

## 3. 导入 / 导出

入口：项目模板列表 → **导入** / 行内 **导出**。

1. **复制提示词** → AI 按目标系统生成模板包 JSON（多端多份用 `---` 分隔；须写出 `templateAssets` 演示账号）。
2. 粘贴 / 上传 → 预览校验 → 确认导入（可同名覆盖）。根级、authProfiles、素材、插件挂载上的未知键拒收；预制接口与流图上的未知键不拦截。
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
| 可追加 | 其余接口、素材、首环境 |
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
