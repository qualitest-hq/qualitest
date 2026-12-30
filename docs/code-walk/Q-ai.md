# Q · AI 造流、Staging、接口设计助手

> 课表第 19 堂。自然语言改图、单元确认、接口设计 patch。Web 与 MCP 共用 normalizer / merger；确认门槛不同，见堂 S。建议分两次：先半自动造流，再接口助手与全自动。

## 过完应能回答

1. 用户点 Staging 的 ✓ 之后，`test_flow.graph_json` 写了没有？  
2. 图的真相在哪？会话消息里存的是什么？  
3. 半自动、全自动、接口助手，落库门槛各是什么？

## 拥有的事实

| 数据 | 权威 |
|---|---|
| 已保存的流图 | `test_flow.graph_json` |
| 会话 | `ai_chat_session` / `ai_chat_message`；只落 user/assistant；patch 在 `result_meta_json` |
| Staging 单元 | 前端 [aiStagingStore.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/stores/aiStagingStore.ts) 提案态 |
| 素材 / 鉴权半自动提案 | 各自 confirm API 通过后才写项目列 |
| 接口设计 patch | 先合入工作台草稿，**人手保存**才写 `test_project_api` |

[FlowDesignPatchConfirmService.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/flow/FlowDesignPatchConfirmService.java)：单条 ✓ 在服务端合并该单元，**不写库**。前端 [useAiStagingConfirm.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useAiStagingConfirm.ts) 里 `STAGING_CONFIRM_NEVER_AUTOSAVES = true`。画布变脏后，仍要走堂 L 的保存。

全自动：成员需 `ai:flow:write`，submit 在跑流前或回合末由 [FlowDesignAutopilotCommitSupport.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/flow/FlowDesignAutopilotCommitSupport.java) 写库，SSE `graphCommitted`。

## 走读路径

**必读**

1. [TestFlowAiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestFlowAiController.java)
2. [TestApiAiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestApiAiController.java)
3. [AiChatController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/ai/AiChatController.java)
4. [TestFlowDesignAgent.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/flow/TestFlowDesignAgent.java)
5. [FlowDesignPatchNormalizer.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/flow/FlowDesignPatchNormalizer.java)
6. [FlowDesignPatchMerger.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/flow/FlowDesignPatchMerger.java)
7. [FlowDesignPatchConfirmService.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/flow/FlowDesignPatchConfirmService.java)
8. [FlowDesignToolExecutor.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/FlowDesignToolExecutor.java)
9. [SubmitFlowDesignUnitTool.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/flow/SubmitFlowDesignUnitTool.java)
10. [FlowDesignAutopilotCommitSupport.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/flow/FlowDesignAutopilotCommitSupport.java)
11. [aiStagingStore.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/stores/aiStagingStore.ts)
12. [AiDesignChatPanel.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/panels/AiDesignChatPanel.vue)
13. [ai-staging.md](../ai-staging.md)

**扫一眼**

- [TestFlowDesignAccessValidator.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/flow/TestFlowDesignAccessValidator.java)（`ai:flow:design` / `ai:flow:write`）
- 素材/鉴权提案 Service
- 接口助手：[ApiDesignAgent.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/apidesign/ApiDesignAgent.java)、[ApiDesignPatchNormalizer.java](../../qualitest-system/src/main/java/com/qualitest/ai/scenario/apidesign/ApiDesignPatchNormalizer.java)、[ApiAiChatPanel.vue](../../qualitest-ui/apps/web/src/views/project/testProject/panels/ApiAiChatPanel.vue)
- 工具定义 JSON：[ai/](../../qualitest-system/src/main/resources/ai)
- 前端：[useAiDesign.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useAiDesign.ts)、[useAiStagingConfirm.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useAiStagingConfirm.ts)、[useAiStagingCanvas.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useAiStagingCanvas.ts)、[confirmFlowDesignUnit.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/utils/confirmFlowDesignUnit.ts)
- [AiAgentRunner.java](../../qualitest-system/src/main/java/com/qualitest/ai/llm/AiAgentRunner.java)（与 MCP 共用循环能力，MCP 无 Staging）

**先跳过**

- Staging 单测
- 子流模板资源
- 管理端会话 CRUD（堂 R）

**主要 HTTP**

- `POST /project/testFlow/ai/design/stream`：造流 SSE  
- `POST /project/testFlow/ai/patch/confirmUnit`：确认一个 Staging 单元  
- `POST .../assetProposal/confirm|reject`、`authProfileProposal/confirm|reject`  
- `POST /project/testProjectApi/ai/design/stream`：接口助手  
- `/ai/models`、`/ai/chat/session*`：运行时会话

## 主流程

**半自动造流**

1. 打开画布 AI 面板，拉模型与会话。  
2. 发送 → `design/stream`，带上当前图。  
3. Agent 跑工具循环，模型多次 `submit_*`，累积单元。半自动不写 `test_flow`、不跑流。  
4. SSE `done` 带 patch；前端亮 Staging。  
5. 用户 ✓ → `confirmUnit`：规范化并合并，返回 `graphJson` 写回画布内存，标脏。  
6. 用户点保存，才写入 `test_flow.graph_json`。  
7. 素材/鉴权提案走各自确认。

空 `nodes` 不能当成功。细则见 Staging 专文。

**全自动**：注入跑流工具；隐式写库后清 Staging 并 reload。

**接口助手**：产出 patch，合入设计/调试草稿，仍须保存接口库。

## 交界

- **R**：当前模型 resolve  
- **L**：保存 / 校验 / 开跑；confirm 不代替保存  
- **J / H**：提案确认后写权威列  
- **F**：接口助手不自动写库  
- **S**：共用工具与 merger；MCP 无 `confirmUnit`  
- **P**：半自动可调插件 AI 工具，不进入 Staging 单元

## 维护时先查

| 改动 | 先打开 |
|---|---|
| ✓ 之后库里的图变了 | ConfirmService 是否被改成写库 |
| 新节点 AI 不会填 | Normalizer 族 + 工具 JSON + 前端 Staging 单元 |
| 全自动没落盘 | `ai:flow:write` 与 AutopilotCommit |
| 刷新后 Staging 丢了 | 消息 meta 的 patch 能否按 summary/full 拉回 |

## 减复杂度

- **留**：半自动 ✓ 只合内存，保存才落库。  
  ✓ 回答「人认不认这份提案」；保存回答「要不要成为图权威」。若 ✓ 直接写库，人还没看完整张图，别人刷新就会看到半成品，也和 CAS 保存抢版本。

- **收**：半自动、全自动、MCP 的确认门槛可以不同，写 `graph_json` 只走流 Service。  
  要不要人确认是产品差异。图怎么写入必须是同一个问题，否则校验、revision、SSE、接口健康回写会有的做有的不做。新节点的默认值按类型加 Normalizer，不要在 Agent 里再写一份。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.3。

## 对照文档

- [ai-staging.md](../ai-staging.md)  
- [project-summary.md](../project-summary.md) §6  
- [mcp.md](../mcp.md)（与 MCP 的差别）

## 自测

- [ ] 能说出 ✓ 与保存是两步  
- [ ] 知道图真相仍在 `graph_json`  
- [ ] 能区分半自动、全自动、接口助手的落库门槛
