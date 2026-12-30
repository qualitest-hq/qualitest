# J · 素材库

> 课表第 7 堂。可复用测值与 `{{asset.*}}`；登录 extract 的落盘目标。

## 过完应能回答

1. 素材存在哪一列？有没有独立素材表在用？  
2. 页面改一条、跑流回写、套模板，三种合并有何不同？  
3. 为什么项目设置的 PUT 改不了素材？

## 拥有的事实

权威列：**`test_project.asset_variables`**（JSON 数组）。条目含 `id`、`key`（项目内唯一）、`remark`、`updateTime`、`value`。

`TestProjectServiceImpl.updateTestProject` 会把入参里的 `assetVariables` 置空，项目 PUT 写不进这一列。专用写入：`TestProjectMapper.updateAssetVariables`。

合并策略在 [AssetLibraryMergeSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/AssetLibraryMergeSupport.java)：

| 策略 | 谁用 |
|---|---|
| `REPLACE_ENTRY` | 素材页改一条 |
| `MERGE_FIELDS` | 跑流 extract 回写、MCP/AI 浅合并后再落盘的路径需对照源码 |
| `SKIP_EXISTING_KEY` | 模板 Apply 种子 |

file 类型素材走堂 U 上传。引用语法 `{{asset.<key>.<field>}}`，与环境变量、流变量并列。

领域类 [TestProjectAsset.java](../../qualitest-system/src/main/java/com/qualitest/project/domain/TestProjectAsset.java) 是接口层视图；持久化仍是项目行上的 JSON。

## 走读路径

**必读**

1. [TestProjectAssetController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectAssetController.java)
2. [TestProjectAssetServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectAssetServiceImpl.java)
3. [TestProjectAssetSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectAssetSupport.java)
4. [AssetLibraryMergeSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/AssetLibraryMergeSupport.java)
5. [TestProjectVariableEntrySupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectVariableEntrySupport.java)
6. [testProjectAsset.js](../../qualitest-ui/apps/web/src/api/project/testProjectAsset.js)
7. [AssetManageDialog.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/AssetManageDialog.vue)
8. [assets.md](../assets.md)

**扫一眼**

- [AssetExtractPersistService.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/AssetExtractPersistService.java)（跑流回写，堂 M）
- [TestProjectMapper.xml](../../qualitest-system/src/main/resources/mapper/project/TestProjectMapper.xml) 的 `selectAssetVariables` / `updateAssetVariables`
- 变量表单：[VariableEntrySheetSection.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/VariableEntrySheetSection.vue)、[useVariableEntrySheet.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useVariableEntrySheet.js)
- AI 提案确认：[TestFlowAiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestFlowAiController.java) 的 `assetProposal/confirm`（堂 Q）

**先跳过**

- 脚本运行期 `setAsset`（不落盘）
- AI 列举工具测试

**页面入口**：项目详情工具栏「素材库」。

**主要 HTTP**（前缀 `/project/testProjectAsset`）：`/list`、`/byKey`、详情、新增、修改、删除。项目权限码 `asset:view` / `asset:edit`。

## 主流程

1. 打开素材库，`GET /list?testProjectId=`。  
2. Service 读 `asset_variables` 并解析条目。  
3. 改条目；file 行先上传拿到 `storagePath`。  
4. `POST` / `PUT`：校验 key 唯一。  
5. 页面更新走 `REPLACE_ENTRY`，写回 JSON，广播变更。  
6. 旧 file 的 `objectKey` 若已无引用，删除对象。

跑流成功后的 extract 由 [AssetExtractPersistService.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/AssetExtractPersistService.java) 写同一列，失败不中断 Run。

## 交界

- **U**：file 上传与清理  
- **M**：extract 落盘  
- **I**：模板种子，同 key 不覆盖  
- **H**：托管头模板引用 `{{asset.*}}`  
- **C**：项目更新不得覆盖本列  
- **Q / S**：半自动提案确认或 MCP upsert

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 条目 JSON 形状 | [TestProjectVariableEntrySupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectVariableEntrySupport.java) + 前端 sheet |
| 合并语义 | [AssetLibraryMergeSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/AssetLibraryMergeSupport.java) 三策略；页面 / 跑流 / 模板入口不要混用 |
| 页面改完跑流又被盖掉 | 两写者都是 last-write 到同一列，先看合并策略 |

## 减复杂度

- **留**：三种合并策略。  
  人手改是整段替换；跑流 extract 是补字段；套模板是已有 key 不覆盖。合成一种语义，要么页面保存冲掉跑流刚写入的值，要么套模板覆盖项目里已改过的素材。

- **收**：页面、extract、模板、AI 都写 `asset_variables` 这一列。  
  策略可以不同，读写这一列只能走 [AssetLibraryMergeSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/AssetLibraryMergeSupport.java) / [TestProjectAssetSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectAssetSupport.java)。某个入口自己拼 JSON，改「key 必须唯一」时必漏。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.4。

## 对照文档

- [assets.md](../assets.md)  
- [flow-variables-and-values.md](../flow-variables-and-values.md)

## 自测

- [ ] 能指出权威列和三种合并策略  
- [ ] 知道项目 PUT 写不进素材  
- [ ] 知道跑流回写与页面保存是两条写路径
