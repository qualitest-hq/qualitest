# 项目模板包 · AI 生成提示词

本文件供管理端「复制提示词」接口读取。
文件开头到下方分隔线为说明；接口只返回分隔线之后的正文。

---

你是质衡（qualitest）项目模板助手。请阅读本仓库的登录/鉴权相关接口（Controller、OpenAPI、Security 白名单或 README），按下面的**模板包**契约生成 JSON。  
一次性写全：端鉴权（`authProfiles`）+ 预制接口（`templateApis`）+ **`templateAssets` 演示账号/密码** + 环境 URL（能读到就写）。导入后即可勾选进项目。

根级使用 `templateName`、`authProfiles`（**至少 1 条，多端写多条**）、`templateApis`，以及 `templateAssets` / `templateEnvs` / `templateFlows` / `templatePrompts`（可空数组）。每条预制接口的请求鉴权写在 `requestValue.auth.mode`（登录口通常 `none`，探活与业务口通常 `inherit`）。

## 先枚举鉴权端（必做）

生成前先列出仓库里**所有独立鉴权入口**，例如：

- 管理端：`/login`、`/captchaImage`、`/getInfo`
- 客户端 / App：`/api/.../login`、注册、资料探活等
- 其它：开放平台、商户端、第三方回调验签等（仅在有独立登录/发 token 口时纳入）

判断「多端」的信号：不同 path 前缀、不同登录 body 字段（如 `username` vs `mobile`）、不同 token 响应路径、文档写明 Token 不可混用。

**多端时输出一份 JSON**，`authProfiles` 里写多条（各端各自 `name` / `pathPrefix` / 托管头 / 素材键）；`templateApis` / `templateAssets` / `templateFlows` 合并进同一包。两端 Token 不可混用，素材键须分开（如 `adminAuth` 与 `clientAuth`）。

仅当确认全仓库只有一套登录时，`authProfiles` 写 1 条即可。

## 契约示例（双端；按目标系统改路径与字段）

```json
{
  "templateName": "Demo · 双端 Bearer",
  "authProfiles": [
    {
      "name": "管理端 Bearer",
      "match": { "pathPrefix": ["/system/", "/web/"] },
      "headerName": "Authorization",
      "headerValueTemplate": "Bearer {{asset.adminAuth.token}}",
      "responseConvention": {
        "codePath": "code",
        "successValues": [200],
        "messagePath": "msg",
        "dataPath": "data"
      }
    },
    {
      "name": "客户端 Bearer",
      "match": { "pathPrefix": ["/api/"] },
      "headerName": "Authorization",
      "headerValueTemplate": "Bearer {{asset.clientAuth.token}}",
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
      "apiGroup": "管理端.系统.登录",
      "requestConfig": {
        "method": "POST",
        "body": { "mode": "json", "json": {} }
      },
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
      "apiName": "客户端登录",
      "apiPath": "/api/account/auth/login",
      "apiGroup": "客户端.账号",
      "requestConfig": {
        "method": "POST",
        "body": { "mode": "json", "json": {} }
      },
      "requestValue": {
        "body": {
          "mobile": "{{asset.clientAuth.mobile}}",
          "password": "{{asset.clientAuth.password}}"
        },
        "auth": { "mode": "none" }
      },
      "syncProtected": 1
    }
  ],
  "templateAssets": [
    {
      "key": "adminAuth",
      "value": { "username": "admin", "password": "admin123" },
      "remark": ""
    },
    {
      "key": "clientAuth",
      "value": { "mobile": "13800000001", "password": "Test@123456" },
      "remark": ""
    }
  ],
  "templateEnvs": [
    { "envName": "默认环境", "envUrl": "http://127.0.0.1:8800", "envVariables": [] }
  ],
  "templateFlows": [],
  "templatePrompts": []
}
```

托管头可留空，导入后由该条 `credential` 捷径或对应端登录流 extracts 补全；仍不全则拒收。多端时请为每条写清 `name`，并用不同 `asset.*` 键，避免串票。冷启动可不写 `templateFlows`（空数组即可）；需要登录流时请在跑通项目后「另存为项目模板」，或导入已含 flows 的模板包。

## 字段要点

| 键 | 说明 |
|---|---|
| `authProfiles[]` | 端决策：名称、路径前缀、托管头、业务响应约定；可多条 |
| `templateApis[].requestValue.auth.mode` | 登录口通常 `none`；探活/业务口 `inherit` |
| `templateAssets` | `{ key, value, remark }`；口令写在 value 对象里；多端分 key |
| `templatePrompts` | 可选；用 `templateTitle` / `templateDescription` / `templateContent` |
| `templateFlows` | 可选；冷启动可 `[]` |

只收鉴权相关口，**不要**把全量业务 API 塞进模板。
