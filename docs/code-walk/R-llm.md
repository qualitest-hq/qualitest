# R · AI 平台配置与观测

> 课表第 18 堂。LLM 厂商 / 模型、连接测试、会话审计。画布里真正对话走堂 Q 的运行时接口。

## 过完应能回答

1. 运行时 Agent 怎么从「当前模型」找到厂商密钥和协议？  
2. 管理页看到的 apiKey 为什么是 `******`，保存时会不会把密钥覆盖掉？  
3. 会话管理 CRUD 和画布会话是不是同一张表、同一套 HTTP？

## 拥有的事实

| 表 | 含义 |
|---|---|
| `ai_llm_vendor` | 协议、baseUrl、明文 api_key、发现类型 |
| `ai_llm_model` | 上游 model 名、启用、思考开关、排序 |
| `ai_chat_session` / `ai_chat_message` | 多轮会话；消息 `result_meta_json` 存 patch / toolTrace |

厂商模板与思考风格在 classpath JSON，不入库。默认超时、步数在 [AiLlmConfigService.java](../../qualitest-system/src/main/java/com/qualitest/ai/config/AiLlmConfigService.java) 常量，不进 `sys_config`。

运行时解析：会话 `current_model_id` → `IAiLlmModelService.resolve` → [RoutingLlmProvider.java](../../qualitest-system/src/main/java/com/qualitest/ai/llm/RoutingLlmProvider.java) 分发 OpenAI 兼容或 Anthropic 兼容客户端。

管理列表/详情对 apiKey 脱敏。更新时若提交的仍是掩码，Service 不覆盖原密钥。

CRUD 四个 Controller 在包 `web.controller.controller`（生成器路径）。连接测试 / 发现模型在 `/ai/llm`。画布会话在 `/ai/chat/...`（堂 Q）。

## 走读路径

**必读**

1. [AiLlmVendorController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/controller/AiLlmVendorController.java)
2. [AiLlmModelController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/controller/AiLlmModelController.java)
3. [AiLlmManagementController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/ai/AiLlmManagementController.java)
4. [AiChatSessionController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/controller/AiChatSessionController.java)
5. [AiChatMessageController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/controller/AiChatMessageController.java)
6. [AiLlmVendorServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/ai/service/impl/AiLlmVendorServiceImpl.java)
7. [AiLlmModelServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/ai/service/impl/AiLlmModelServiceImpl.java)
8. [RoutingLlmProvider.java](../../qualitest-system/src/main/java/com/qualitest/ai/llm/RoutingLlmProvider.java)
9. [AiLlmConfigService.java](../../qualitest-system/src/main/java/com/qualitest/ai/config/AiLlmConfigService.java)
10. [provider-templates.json](../../qualitest-system/src/main/resources/ai/llm/provider-templates.json)

**扫一眼**

- domain 四个实体
- [ModelDiscoveryService.java](../../qualitest-system/src/main/java/com/qualitest/ai/llm/discovery/ModelDiscoveryService.java)、OpenAI / Anthropic 客户端
- 前端 [aiLlmVendor](../../qualitest-ui/apps/web/src/views/ai/aiLlmVendor/index.vue)、[aiLlmModel](../../qualitest-ui/apps/web/src/views/ai/aiLlmModel/index.vue)、[aiChatSession](../../qualitest-ui/apps/web/src/views/ai/aiChatSession/index.vue)、[aiChatMessage](../../qualitest-ui/apps/web/src/views/ai/aiChatMessage/index.vue)
- [aiLlmVendor.js](../../qualitest-ui/apps/web/src/api/ai/aiLlmVendor.js) 等
- 运行时会话服务 [AiChatConversationService.java](../../qualitest-system/src/main/java/com/qualitest/ai/service/AiChatConversationService.java)（与管理 CRUD 的 [IAiChatSessionService.java](../../qualitest-system/src/main/java/com/qualitest/ai/service/IAiChatSessionService.java) 分开）

**先跳过**

- Excel 导出
- 历史窗口、modelsdev 细节
- 画布 Agent 循环（堂 Q）

**页面入口**：平台配置下的 AI 厂商、模型、会话、消息。造流面板选模型走 `GET /ai/models`，响应里不含 apiKey。

## 主流程

1. 新增厂商，用 provider-templates 填默认地址和协议。  
2. 连接测试（不落库）。  
3. 保存厂商；改 baseUrl / apiKey 会使发现缓存失效。  
4. 模型页发现远端列表，与库内 diff。  
5. 勾选同步进 `ai_llm_model`。  
6. 设计面板拉可用模型。  
7. Agent 按会话当前模型 resolve 出密钥与协议。  
8. Routing 层调用上游。

管理端会话/消息页只做观测；删会话会碰到与画布同一对表，操作前先确认。

## 交界

- **Q / S**：只通过 `resolve` 用模型，不直接读厂商页  
- 管理 CRUD 与画布会话共用 `ai_chat_*`

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新协议 | Provider 类型 + 客户端 + 发现适配器 |
| 保存后密钥丢了 | 掩码判断 |
| 造流选不到模型 | 模型是否启用、厂商是否可 resolve |
| 超时/步数 | [AiLlmConfigService.java](../../qualitest-system/src/main/java/com/qualitest/ai/config/AiLlmConfigService.java) |

## 减复杂度

- **留**：运行时只通过模型 resolve 拿厂商。  
  管理页回答「配了哪些厂商和密钥」；运行时回答「这次用哪个模型、密钥从哪取」。Agent 若直接读管理页表，超时、启用状态、掩码密钥会各解析一套。

- **收**：管理端会话 CRUD 与画布会话共用表，管理页宜只读。  
  观测需要只读列表。管理页若也能改消息，会和正在进行的 Staging、会话状态打架。写入只留运行时那条。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.10。

## 对照文档

- [ai-staging.md](../ai-staging.md)（会话 meta 里有什么）

## 自测

- [ ] 能走完厂商 → 模型 → resolve → 上游  
- [ ] 知道掩码保存不会覆盖真密钥  
- [ ] 知道管理页与画布会话 HTTP 不是同一套
