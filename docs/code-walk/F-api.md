# F · 接口资产

> 课表第 8 堂。method/path、分组、请求/响应结构、调试测值、同步保护。

## 过完应能回答

1. `request_config` 和 `request_value` 各存什么？  
2. 打开接口详情时，为什么返回的 `requestConfig` 里能看到测值？  
3. 跑流读的是接口行上的测值，还是节点自己的 [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)？

## 拥有的事实

| 表 / 列 | 含义 |
|---|---|
| `test_project_api.request_config` | 结构：method、参数声明、schema，不含调试测值 |
| `response_config` | 响应结构 |
| `request_value` | 调试测值桶：headers / cookies / auth / query / path / body |
| `response_value` | 响应示例 |
| `sync_protected` | `1` 时导入整条跳过 |
| `pre/post_request_script` | 调试前后置脚本 |
| `test_project_api_group` | 分组树 |

详情 GET 会 overlay：把测值叠进返回的结构，同时仍返回库里的 [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)。保存时 `peelStructureTestValues` 把行上的试填值剥回测值列。

跑流**不读、不回落**接口行的 [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)；节点有自己的 `data.requestValue`。形状见 [http-config-and-values.md](../http-config-and-values.md)。

`auth.mode` 必须是 `none` / `inherit` / `override`，非法不改写成 inherit。鉴权细则在堂 H。

前端同语义：[applyRequestValueToStructure.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/applyRequestValueToStructure.js) 对应后端 `overlayRequestValue`；[requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts) 的六桶对应 [RequestValueSupport.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/RequestValueSupport.java)。

## 走读路径

**必读**

1. [TestProjectApiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectApiController.java)
2. [TestProjectApiGroupController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectApiGroupController.java)
3. [TestProjectApiServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectApiServiceImpl.java)
4. [TestProjectApiEffectiveConfigResolver.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectApiEffectiveConfigResolver.java)
5. [TestProjectApi.java](../../qualitest-system/src/main/java/com/qualitest/project/domain/TestProjectApi.java)
6. [ApiTestValuePeelSupport.java](../../qualitest-system/src/main/java/com/qualitest/api/util/ApiTestValuePeelSupport.java)
7. [RequestValueSupport.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/RequestValueSupport.java)
8. [testProject/detail.vue](../../qualitest-ui/apps/web/src/views/project/testProject/detail.vue)
9. [ApiDesignTab.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ApiDesignTab.vue)
10. [testProjectApi.js](../../qualitest-ui/apps/web/src/api/project/testProjectApi.js)
11. [http-config-and-values.md](../http-config-and-values.md)

**扫一眼**

- 分组 Service / [TestProjectApiGroupResolveSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectApiGroupResolveSupport.java)
- [applyRequestValueToStructure.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/applyRequestValueToStructure.js)、[requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)
- [useApiDebugPersist.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useApiDebugPersist.js)（调试保存）
- 保存后回写引用流健康：[ApiFlowHealthPersistService.java](../../qualitest-system/src/main/java/com/qualitest/flow/diagnose/ApiFlowHealthPersistService.java)

**先跳过**

- Excel 导出
- 画布 HTTP 节点属性（堂 L；overlay 会复用同一前端函数）

**页面入口**：项目详情左侧接口树，右侧设计 / 调试 / 流引用。

**主要 HTTP**

- `/project/testProjectApi`：`/apiTree`、列表、详情、`flowReferences`、`diagnoseImpacts`、CRUD  
- `/project/testProjectApiGroup`：分组 CRUD  

项目权限码 `api:view` / `add` / `edit` / `remove`。

## 主流程

1. `GET /apiTree` 拉分组和接口。  
2. 点接口 `GET /{id}`：overlay 有效配置，并填托管鉴权头（H）。  
3. 设计页改结构与 `auth.mode`；调试页改测值。  
4. `PUT`：剥测值、校验 auth。  
5. 回写引用流的 `api_health_*`。  
6. 前端再拉详情，重新 overlay。

## 交界

- **T**：调试台消费 overlay 后的详情  
- **H**：设计页 auth、详情托管头  
- **G**：导入写入同一两张表  
- **I**：模板预制接口种子进 `test_project_api`  
- **L / M**：流节点绑 `apiId`；跑流只认节点测值

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 结构 / 测值分仓 | 后端 peel + 前端 `toPersistRequestValue` |
| 新测值桶 | [RequestValueSupport.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/RequestValueSupport.java) + [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts) + 两端 overlay |
| 跑流请求体不对 | 先确认读的是节点 [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)，不要误用调试 overlay |
| 导入覆盖了手改 | `sync_protected` |

## 减复杂度

- **留**：结构列、调试测值列、节点测值分仓。  
  结构回答「允许哪些参数」；调试测值回答「调试台这次填了什么」；节点测值回答「流这次跑什么」。合成一份后，调试改 token 会改接口定义，跑失败流会污染调试台。

- **收**：详情 overlay 把测值叠到结构上给人看；前后端又各有一份叠值实现。  
  叠值只发生在读路径。两边规则漂了，详情里看到的请求和真正落库的测值会对不上。运行和落库以后端为准；前端副本能删就删。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.3、§2.1。

## 对照文档

- [http-config-and-values.md](../http-config-and-values.md)  
- [project-summary.md](../project-summary.md) §3

## 自测

- [ ] 能区分结构列、调试测值列、节点测值  
- [ ] 知道详情 overlay 只发生在读路径  
- [ ] 知道跑流不回落接口行测值
