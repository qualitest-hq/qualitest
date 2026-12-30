# K · 用户项目偏好

> 课表第 4 堂。每人每个项目记住默认环境，并持有项目 Token。

## 过完应能回答

1. 打开项目详情时，当前环境从哪张表读出来？  
2. 项目 Token 存在哪、谁有权刷新？  
3. 偏好行在什么时候被自动创建？

## 拥有的事实

表 **`test_project_user_setting`**：`test_project_id`、`user_id`、`project_token`、`test_project_env_id`、软删。

领域类在 common，不在 system：

[TestProjectUserSetting.java](../../qualitest-common/src/main/java/com/qualitest/project/domain/TestProjectUserSetting.java)

没有列表页。读取走 C 的 `GET /project/testProject/myProjectContext`。若行不存在，`getUserSettingForProjectSetting` 会在「是成员或超管、且项目里已有环境」时自动建一行。

Token 给 IDEA 导入和 MCP 用，见堂 00。刷新需要项目权限 `token:use`。校验 Token 时复核该用户仍是成员且仍有 `token:use`。

## 走读路径

**必读**

1. [TestProjectUserSettingController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectUserSettingController.java)
2. [TestProjectUserSettingServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectUserSettingServiceImpl.java)
3. [TestProjectUserSetting.java](../../qualitest-common/src/main/java/com/qualitest/project/domain/TestProjectUserSetting.java)
4. [TestProjectUserSettingMapper.xml](../../qualitest-system/src/main/resources/mapper/project/TestProjectUserSettingMapper.xml)

**扫一眼**

- [testProject/detail.vue](../../qualitest-ui/apps/web/src/views/project/testProject/detail.vue) 工具栏环境选择与 `handleEnvChange`
- [useProjectSettingDrawer.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useProjectSettingDrawer.js)（Token / MCP 展示）
- [testProjectUserSetting.js](../../qualitest-ui/apps/web/src/api/project/testProjectUserSetting.js)
- 基线 SQL 中的 `test_project_user_setting`

**先跳过**

- [ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java) 实现（堂 00）
- MCP JSON-RPC（堂 S）

**主要 HTTP**（前缀 `/project/testProjectUserSetting`）

| 方法 | 路径 | 作用 |
|---|---|---|
| POST | `/edit` | 保存默认环境；只能改自己的行 |
| PUT | `/updateEnv` | 同类更新（详情工具栏走 `edit`） |
| POST | `/refreshToken/project/{testProjectId}` | 轮换 Token |

## 主流程

1. 打开项目详情。  
2. `myProjectContext` 带回 `setting.testProjectEnvId`。  
3. 工具栏下拉列出 E 的环境。  
4. 切换环境 → `POST .../edit`。  
5. 调试台和跑流使用当前选中环境。

设置抽屉展示 Token 与 MCP 连接说明；没有 `token:use` 时这两块不出现。

## 交界

- **D**：入项 / 退项时建行或清理；Token 权限 `token:use`  
- **E**：`test_project_env_id` 必须指向仍存在的环境  
- **00 / G / S**：Token 校验  
- **C**：`myProjectContext` 把偏好一并返回

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 默认环境记不住 | [testProject/detail.vue](../../qualitest-ui/apps/web/src/views/project/testProject/detail.vue) 是否调用 `edit`；自动建行条件 |
| Token 无效 | `validateProjectToken`；角色是否还有 `token:use` |
| 空环境哨兵 | 前端 `TOOLBAR_NO_ENV_ID = '0'` |

## 减复杂度

- **留**：Token 与默认环境同表。  
  两者都是「这个人在这个项目记住什么」，既不是项目配置，也不是成员表。拆成两张表，读 `myProjectContext` 要拼两次，收益很小。

- **收**：[TestProjectUserSettingController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectUserSettingController.java) 同时有 `/edit` 与 `/updateEnv`，详情页走 `edit`。  
  两个接口都能改默认环境，是同一个问题写了两遍。修空环境哨兵或校验时容易只改一个，另一个仍能写成非法值。留一个即可。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.8。

## 对照文档

- [business-modules.md](../business-modules.md) §K  
- 堂 00、E、S

## 自测

- [ ] 能指出 Token 列和默认环境列在同一张表  
- [ ] 知道读偏好走 `myProjectContext`，没有独立列表接口  
- [ ] 知道刷新 Token 要 `token:use`
