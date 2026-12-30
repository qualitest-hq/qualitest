# 00 · 产品门禁（登录 JWT 与项目 Token）

> 课表第 1 堂。若依用户/角色/菜单 CRUD 跳过；这里只看请求怎样进到质衡业务。

## 过完应能回答

1. Web 打开项目页，请求靠什么证明「已登录」？  
2. IDEA 导接口和 Cursor MCP 靠什么证明「这个项目的这个人」？  
3. 项目内细粒度能力（`api:edit`、`mcp:run` 等）在哪一层校验？

## 拥有的事实

| 事实 | 落点 |
|---|---|
| Web 登录态 | JWT；[TokenService.java](../../qualitest-framework/src/main/java/com/qualitest/framework/web/service/TokenService.java) 把 [LoginUser.java](../../qualitest-common/src/main/java/com/qualitest/common/core/domain/model/LoginUser.java) 放 Redis |
| 项目 Token | `test_project_user_setting.project_token`（模块 K） |
| 项目能力 | 成员角色权限码（模块 D）；门禁方法是 `requireCapability`，没有单独的项目权限切面 |
| 平台菜单权 | `@PreAuthorize("@ss.hasPermi('project:…')")`，和项目能力是两层 |

通道按**路径**分开，不要混：

| 通道 | 路径 | 凭证 |
|---|---|---|
| Web / 平台 REST | `/project/**`、`/dashboard/**`、`/test/**`、`/ai/**` 等 | `Authorization: Bearer <JWT>` |
| IDEA 等开放导入 | `/api/project/**`（MCP 除外的业务口） | 头 `X-Project-Token` |
| MCP | `/api/project/mcp` | **同一** `X-Project-Token` |
| 开放 HTTP 入站 | 已保存 `http-entry` 的原样业务 path，例如 `/v3/refund` | 无平台登录；仅已登记 method+path 匿名 |

[ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java) 只处理 URI 以 `/api/project/` 开头的请求。Web 的 `/project/**` 不走这道滤器。

平台超管在项目内按虚拟角色 `sysAdmin` 处理，拿到 [TestProjectMemberPerm.java](../../qualitest-system/src/main/java/com/qualitest/project/enums/TestProjectMemberPerm.java) 全部码。

## 走读路径

**必读**

1. [SecurityConfig.java](../../qualitest-framework/src/main/java/com/qualitest/framework/config/SecurityConfig.java) — 哪些路径 `authenticated`、哪些 `permitAll`（含已登记开放路由、`/api/project/**` 的匿名 JWT）
2. [JwtAuthenticationTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/JwtAuthenticationTokenFilter.java) — 有 JWT 才填安全上下文
3. [TokenService.java](../../qualitest-framework/src/main/java/com/qualitest/framework/web/service/TokenService.java) — 发 token / 校验
4. [PermitAllUrlProperties.java](../../qualitest-framework/src/main/java/com/qualitest/framework/config/properties/PermitAllUrlProperties.java) — `@Anonymous` 如何进白名单
5. [ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java) — 校验 `X-Project-Token`；MCP 401 回 JSON-RPC，其它 `/api/project/` 回 `{code,msg}`
6. [ProjectController.java](../../qualitest-common/src/main/java/com/qualitest/common/core/controller/ProjectController.java) — 从 request 属性取 `testProjectId` / `userId`
7. [ProjectConstants.java](../../qualitest-common/src/main/java/com/qualitest/common/constant/ProjectConstants.java) — 头名、MCP 路径、request 属性名
8. [ProjectApiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/api/ProjectApiController.java) — IDEA 导入入口，继承 [ProjectController.java](../../qualitest-common/src/main/java/com/qualitest/common/core/controller/ProjectController.java)
9. [McpStreamableHttpController.java](../../qualitest-admin/src/main/java/com/qualitest/web/mcp/McpStreamableHttpController.java) — MCP 入口
10. [TestProjectUserSettingServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectUserSettingServiceImpl.java) — `validateProjectToken`

**扫一眼**

- [PermissionService.java](../../qualitest-framework/src/main/java/com/qualitest/framework/web/service/PermissionService.java)（`@ss.hasPermi`）
- [McpProjectGateResolver.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpProjectGateResolver.java)（MCP 能力，堂 S 再精读）
- 任意一个业务 Controller 上的 `requireCapability` 调用，例如 [TestProjectApiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectApiController.java)

**先跳过**

- 登录页、验证码、RuoYi 用户角色菜单
- Redis 序列化细节

Web 业务 Controller 继承 [BaseController.java](../../qualitest-common/src/main/java/com/qualitest/common/core/controller/BaseController.java)。只有 [ProjectApiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/api/ProjectApiController.java) 和 [McpStreamableHttpController.java](../../qualitest-admin/src/main/java/com/qualitest/web/mcp/McpStreamableHttpController.java) 继承 [ProjectController.java](../../qualitest-common/src/main/java/com/qualitest/common/core/controller/ProjectController.java)。

## 主流程

**Web 调项目 API**

1. `POST /login` 发 JWT。  
2. 浏览器带 `Authorization`。  
3. [JwtAuthenticationTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/JwtAuthenticationTokenFilter.java) 装入 [LoginUser.java](../../qualitest-common/src/main/java/com/qualitest/common/core/domain/model/LoginUser.java)。  
4. [ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java) 因路径不是 `/api/project/` 而直接放行。  
5. Controller 先过菜单权 `@ss.hasPermi`。  
6. 项目内动作再 `requireCapability(testProjectId, 权限码)`。  
7. Service 执行。

**IDEA / MCP**

1. 客户端带 `X-Project-Token`。  
2. Filter 按 token 查 `test_project_user_setting`，写入 request 属性。  
3. [ProjectController.java](../../qualitest-common/src/main/java/com/qualitest/common/core/controller/ProjectController.java) 取出项目 id 与用户 id。  
4. IDEA：校验 `plugin:api:import`。MCP：进 JSON-RPC，再按角色 `mcp:*` 裁工具。

项目 Token 在设置抽屉可见；复制 MCP 配置见 [mcpClientConfig.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/mcpClientConfig.js)（路径必须与 `ProjectConstants.MCP_ENDPOINT` 一致）。角色失去 `token:use` 时会清掉该用户在该项目的 Token。

## 交界

- **K**：Token 与默认环境都在 `test_project_user_setting`
- **D**：`token:use`、`plugin:api:import`、`mcp:*`
- **G / S**：开放路径的两个消费者
- **O**：已登记开放路由匿名放行，鉴权在图内节点，不走本堂两套凭证

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新的 Web 项目接口 | 挂 `/project/**`，JWT + 菜单权 + `requireCapability` |
| 新的开放接口 | 挂 `/api/project/`，自动进 Token 滤器 |
| MCP 路径或头名 | [ProjectConstants.java](../../qualitest-common/src/main/java/com/qualitest/common/constant/ProjectConstants.java) 与前端 [mcpClientConfig.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/mcpClientConfig.js) |
| 401 格式 | [ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java) 按 MCP / 非 MCP 分支 |
| 新项目能力 | 模块 D 的枚举与 `requireCapability`，不是新切面 |

## 减复杂度

判断先看 [Y §0](./Y-simplify.md)。

- **留**：Web JWT、项目 Token、开放入站匿名，按进门问题分开。  
  这是三个不同的进门问题：人已经登录浏览器；IDEA/MCP 没有管理端会话；外部系统来调图、鉴权放在图里。开放入站不再靠固定前缀，只放行已登记的 method+path。合成一种 Token，要么逼外部调用方先拿管理端账号，要么让浏览器接口也变成匿名。项目里能做什么，仍统一看成员能力码。

- **收**：项目能力没有切面，全靠各接口手写 `requireCapability`。  
  这里要收的是「别再发明第四套门禁」。新增接口若自己判断角色名或漏写能力码，编译仍能过，成员就会越权或被误拦。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.6。

## 对照文档

- [mcp.md](../mcp.md) §0 权限场景  
- 模块 D、K、S

## 自测

- [ ] 能画出 Web 请求从 JWT 到 `requireCapability` 的顺序  
- [ ] 能说明 IDEA 与 MCP 共用 Token、靠路径和 401 体区分  
- [ ] 知道项目能力没有 AOP，漏写 `requireCapability` 就会漏门禁
