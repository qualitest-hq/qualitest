# N · 运行中心与套件批量跑

> 课表第 15 堂。按环境看队列；套件编排多流 / 多场景，真正执行仍走堂 M 的 `triggerRun`。

## 过完应能回答

1. 套件跑的循环在前端还是后端？  
2. 运行中心「进行中 / 排队」的权威在表还是 Redis？  
3. 套件项如何对应到一次正式 Run？

## 拥有的事实

| 表 | 含义 |
|---|---|
| `test_suite` | 套件头；`stop_on_non_pass` |
| `test_suite_item` | 流 id + 入口节点 + 场景 id + 排序 |
| `test_suite_run` | 一次套件跑；`test_suite_id` 可空表示临时多选；可覆盖环境 |
| `test_suite_run_item` | 项快照；`test_flow_run_id` 绑定正式 Run |

保存套件是项**整表替换**。

运行中心活动区与排队在 Redis（`qualitest:run-hub:`、`qualitest:env-run:*`）。最近 Run 读 `test_flow_run`。并发策略列在项目表，由堂 C 保存、本堂消费。

前端套件跑：`start` 之后轮询套件 Run；不要再让页面逐条 `trigger`。

## 走读路径

**必读**

1. [TestSuiteController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestSuiteController.java)
2. [TestSuiteRunController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestSuiteRunController.java)
3. [TestProjectController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectController.java)（runHub 段）
4. [TestSuiteServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestSuiteServiceImpl.java)
5. [TestSuiteRunServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestSuiteRunServiceImpl.java)
6. [ProjectRunHubServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/ProjectRunHubServiceImpl.java)
7. [EnvRunConcurrencyService.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunConcurrencyService.java)
8. [EnvRunSlotLifecycle.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunSlotLifecycle.java)
9. [TestSuiteList.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/TestSuiteList.vue)
10. [ProjectRunHubDialog.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ProjectRunHubDialog.vue)
11. [useFlowBatchRun.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/useFlowBatchRun.ts)

**扫一眼**

- [testSuite.ts](../../qualitest-ui/apps/web/src/api/project/testSuite.ts)、[testSuiteRun.ts](../../qualitest-ui/apps/web/src/api/project/testSuiteRun.ts)
- [ProjectRunHubEntry.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ProjectRunHubEntry.vue)、[SuiteRunResultPanel.vue](../../qualitest-ui/apps/web/src/views/project/testFlow/components/SuiteRunResultPanel.vue)
- [waitQueuedRun.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/composables/waitQueuedRun.ts)、[batchRunScenarios.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/utils/batchRunScenarios.ts)
- 路由 `/project/testProject/suites/:testProjectId`

**先跳过**

- 套件 Excel、生成器样板

**主要 HTTP**

- `/project/testSuite`：CRUD  
- `/project/testSuiteRun`：`/start`、详情、abort、项上 bind/finish（导演在服务端）  
- `/project/testProject/{id}/runHub`：中心数据、取消排队、用 queueItemId 换 runId、取消进行中项

## 主流程

1. 套件页保存：旧项逻辑删，再插入新项。  
2. `POST /project/testSuiteRun/start`：写 running 头 + pending 项，异步开跑。  
3. `executeSuiteRun` 逐项调用 `triggerRun(..., suite)`。  
4. 若排队，等到正式 `runId` 再 `bindRun`。  
5. 等待该 Run 离开 running，回写项状态并汇总头计数。  
6. `stopOnNonPass` 时后续项 skipped。  
7. 页面只轮询套件 Run；步骤详情仍看 `test_flow_run_step`。

运行中心入口挂在流列表、套件列表、画布顶栏、项目详情。

## 交界

- **M**：唯一执行入口仍是 `triggerRun`  
- **E / C**：环境槽与并发模式  
- **L**：套件项引用的入口/场景定义在图 JSON  
- **O**：开放入站 Run 会出现在最近列表，但不占环境串行槽

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 套件漏跑 / 重跑 | `executeSuiteRun` 循环 |
| 排队卡死 | 终态是否 [EnvRunSlotLifecycle.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunSlotLifecycle.java) 释放 |
| 取消排队无效 | `cancelQueuedRun` 与 qid |
| 保存后项丢了 | 整表替换逻辑 |

## 减复杂度

- **留**：套件只编排，真正执行仍走 `triggerRun`。  
  套件回答「这一批按什么顺序、失败停不停」；引擎回答「这一次怎么占槽、逐步落库、暂停」。若套件自己跑流，改 M 的暂停或排队，套件还会用旧逻辑。

- **留**：运行中心活动区在 Redis，最近历史在 `test_flow_run`。  
  「正在跑 / 排队」是瞬时队列，要快占快放；跑完的记录重启后还要能查。排队做成表，每次心跳都写库；历史只放 Redis，重启就丢。

- **收**：禁止前端再逐条 `trigger`。  
  若页面自己循环 trigger，`stopOnNonPass` 和 `bindRun` 会和后端导演各写一套，关掉浏览器套件就停。

- **收**：终态释放槽只走 [EnvRunSlotLifecycle.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunSlotLifecycle.java)。  
  若某条失败路径自己删 Redis 键而不走 Lifecycle，槽不放，后面的 Run 会一直排队。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.7、§1.8。

## 对照文档

- [debug-and-suite.md](../debug-and-suite.md)

## 自测

- [ ] 知道套件导演在服务端  
- [ ] 能区分 Redis 活动区与 `test_flow_run` 最近列表  
- [ ] 知道项通过 `test_flow_run_id` 挂到正式 Run
