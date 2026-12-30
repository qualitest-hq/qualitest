# S · MCP 与外部 Agent

> 课表第 20 堂。Streamable HTTP JSON-RPC、项目 Token、与造流工具共用实现。MCP 项目权限由成员角色 `mcp:*` 决定，门控委托 `hasPerm`。

## 过完应能回答

1. MCP 默认能做什么？怎样才能写流、跑流、导接口？  
2. 有写流权时，`submit` 成功后图写到哪？和 Web Staging 有何不同？  
3. Token 本身有没有写流开关？

## 拥有的事实

无 MCP 专用业务表。会话在进程内 [McpSessionRegistry.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/protocol/McpSessionRegistry.java)。

Token 仍是 `test_project_user_setting.project_token`，绑定项目 + 用户。头名 `X-Project-Token`，路径 `/api/project/mcp`。

项目权限来自成员角色权限码，经 [McpProjectGateResolver.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpProjectGateResolver.java) 委托 `hasPerm` 后收成 [McpProjectGates.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpProjectGates.java)：

| 码 | 作用 |
|---|---|
| `mcp:read` | 只读工具 |
| `mcp:flow:write` | 写流 |
| `mcp:run` | 跑流 |
| `mcp:api:import` | 导接口 |

Token 只证明身份。角色没有对应 `mcp:*` 时，工具列表里就不会出现写/跑/导。

写流成功后，图真相仍是 `test_flow.graph_json`。CALL 会话：有写权时 submit 成功即落库。TURN 会话：会话内累积，跑流前再写库。Web 半自动则是 ✓ 只合内存，保存才落库。

改角色 MCP 权限后，已连接客户端要重连再 `tools/list`。

## 走读路径

**必读**

1. [McpStreamableHttpController.java](../../qualitest-admin/src/main/java/com/qualitest/web/mcp/McpStreamableHttpController.java)
2. [ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java)
3. [McpJsonRpcDispatcher.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/protocol/McpJsonRpcDispatcher.java)
4. [McpToolInvokeService.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpToolInvokeService.java)
5. [McpProjectGateResolver.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpProjectGateResolver.java)
6. [McpProjectGates.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpProjectGates.java)
7. [McpSession.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/protocol/McpSession.java)
8. [TestProjectMemberPerm.java](../../qualitest-system/src/main/java/com/qualitest/project/enums/TestProjectMemberPerm.java)（mcp 段）
9. [FlowDesignToolNames.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/FlowDesignToolNames.java)
10. [mcp.md](../mcp.md)

**扫一眼**

- [McpSessionRegistry.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/protocol/McpSessionRegistry.java)、[McpSessionOpen.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/protocol/McpSessionOpen.java)（CALL / TURN）
- [McpPromptResourceService.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpPromptResourceService.java)、Cursor Skill 下发
- MCP 专用跑流/报告/导入工具类
- [mcp-protocol-tools.json](../../qualitest-system/src/main/resources/ai/mcp-protocol-tools.json)
- 写流租约 [FlowEditLeaseService.java](../../qualitest-system/src/main/java/com/qualitest/flow/sync/FlowEditLeaseService.java)
- 前端：[mcpClientConfig.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/mcpClientConfig.js)、[ProjectSettingDrawer.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ProjectSettingDrawer.vue)、[mcpAgentGuides.js](../../qualitest-ui/apps/web/src/api/common/mcpAgentGuides.js)、顶栏 [CursorSkill/index.vue](../../qualitest-ui/apps/web/src/components/Qualitest/CursorSkill/index.vue)

**先跳过**

- MCP 单测
- IDEA 插件仓（Token 的另一个消费者）

**主要 HTTP**

- `POST /api/project/mcp`：JSON-RPC  
- `GET /api/project/mcp`：SSE，须带 `Mcp-Session-Id`  
- `GET /common/mcpAgentGuides`：登录后取规程  
- Token 刷新：堂 K

`@Anonymous` 只跳过 JWT；Token 滤器仍要过。失败体是 JSON-RPC error。

## 主流程

1. 成员在设置抽屉取 Token，复制 MCP URL。  
2. 客户端 `initialize`；滤器校验 Token。  
3. Dispatcher 按 CALL 或 TURN 建会话，响应头回 `Mcp-Session-Id`。  
4. GET 建 SSE。  
5. `tools/list` 按门控裁剪，并合并项目可用插件的 AI 工具。  
6. `tools/call`：校验白名单与门控；写/跑/导需要操作者 userId；写流先抢编辑租约。  
7. 只读直接返回。有写流权则按 CALL/TURN 策略落库。打开中的画布走外部变更同步，脏稿或未决 Staging 不会被静默盖掉。  
8. 人在 Web 上继续看图、跑流或手改。

规程与 Skill 会按门控裁剪。项目级 MCP **只读**是默认口径；写能力必须显式授角。

## 交界

- **00 / K**：Token  
- **D**：`mcp:*`  
- **Q**：同一套工具、Normalizer、Merger；落库门槛不同  
- **G**：`import_apis`  
- **M**：`run_test_flow`  
- **L**：写图与租约、SSE  
- **P**：插件 MCP 工具

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新工具 | [FlowDesignToolNames.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/FlowDesignToolNames.java) 分类 + tools JSON + Executor + mcp-tool-io |
| 有 Token 却调不了写流 | 角色是否含 `mcp:flow:write` |
| CALL/TURN 落库时机 | [McpSession.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/protocol/McpSession.java) + [McpToolInvokeService.java](../../qualitest-system/src/main/java/com/qualitest/ai/mcp/McpToolInvokeService.java) |
| 客户端连不上 | 路径、头名与前端复制配置是否一致 |
| 与 Web 行为不一致 | 先对共用 merger，再对落库门槛 |

## 减复杂度

- **留**：Token 证明身份，MCP 项目权限看角色 `mcp:*`。  
  Token 只回答「是不是这个项目的这个人」。默认只读、能不能写流，看成员角色。把写权做进 Token，改角色后旧 Token 仍能写，或者刷新 Token 就丢掉权限模型。

- **收**：与 Web 共用工具和 merger；CALL / TURN 只是落库时机不同。  
  MCP 若再做一套改图模型，Web 修了节点默认值，MCP 提交的图仍是旧形状。CALL 与 TURN 只差何时写库，图怎么合并仍共用。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.3。

## 对照文档

- [mcp.md](../mcp.md)  
- [mcp-tool-io.md](../mcp-tool-io.md)  
- [ai-staging.md](../ai-staging.md)

## 自测

- [ ] 知道默认只读、MCP 项目权限在角色不在 Token  
- [ ] 能对比 MCP 写库与 Staging 确认  
- [ ] 知道改权限后要重连
