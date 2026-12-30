# C · 测试项目

> 课表第 2 堂。项目是隔离边界：成员、环境、接口、流、素材、鉴权都挂在项目上。

## 过完应能回答

1. 新建一个项目时，除了 `test_project` 行，还会顺带写出哪些表？  
2. `test_project` 同一行上，哪些列归 C，哪些列归 H / J？  
3. 项目策略（并发、暂停、开放外联、调试发送方式）从哪张页面保存？

## 拥有的事实

表 **`test_project`**。一行同时挂多模块权威，落在项目行不等于全归 C 改：

| 归 C | 归别人 |
|---|---|
| 名称、所有者、软删、`run_concurrency_mode`、`allow_pause`、`open_http_allow_external`、`debug_http_transport`、`inspection_profile` | `auth_profiles` → **H** |
| 缓存：`api_count`、`last_api_sync_time` | `asset_variables` → **J**（项目 PUT 会把该字段置 null，禁止从 C 覆盖） |

`updateTestProject` 可以写 `auth_profiles`（设置抽屉提交时）。素材只走 J 的专用更新。

创建项目还会写入：所有者成员（D）、默认私有环境（E）、当前用户的项目偏好（K）。若勾了模板，插入后再走 Apply（I）。

转让所有者没有独立的 C 接口：在成员模块把某人设为 `owner`，走 `PROJECT_TRANSFER`。

`GET /project/testProject/{id}` 与 `myProjectContext` 用 `@ps.isMember` 做项目隔离。列表对非超管按成员过滤。另存模板要 `project:edit`。

## 走读路径

**必读**

1. [TestProjectController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectController.java)
2. [TestProjectServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectServiceImpl.java)
3. [TestProject.java](../../qualitest-system/src/main/java/com/qualitest/project/domain/TestProject.java)
4. [TestProjectMapper.xml](../../qualitest-system/src/main/resources/mapper/project/TestProjectMapper.xml)
5. [testProject.js](../../qualitest-ui/apps/web/src/api/project/testProject.js)
6. [testProject/index.vue](../../qualitest-ui/apps/web/src/views/project/testProject/index.vue)
7. [testProject/detail.vue](../../qualitest-ui/apps/web/src/views/project/testProject/detail.vue)
8. [ProjectSettingDrawer.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ProjectSettingDrawer.vue)

**扫一眼**

- [useProjectSettingDrawer.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useProjectSettingDrawer.js)
- [TestProjectResult.java](../../qualitest-system/src/main/java/com/qualitest/project/result/TestProjectResult.java)
- [project-summary.md](../project-summary.md) §2 的 `test_project` JSONC
- 创建时模板 Apply：[ProjectAuthTemplateApplyService.java](../../qualitest-system/src/main/java/com/qualitest/project/support/ProjectAuthTemplateApplyService.java)（堂 I 精读）

**先跳过**

- 详情页里的接口设计、调试台、画布
- 运行中心接口（挂在同一 Controller，堂 N 再读）

**页面入口**

- 列表：菜单「测试项目」→ [testProject/index.vue](../../qualitest-ui/apps/web/src/views/project/testProject/index.vue)  
- 详情（隐藏路由）：`/project/testProject/detail/:testProjectId`  
- 设置抽屉：列表「设置」或详情里打开；C 管调试发送、流检查、跑流并发、跑流策略

**主要 HTTP**（前缀 `/project/testProject`）

| 方法 | 路径 | 作用 |
|---|---|---|
| GET | `/list` | 项目列表 |
| POST | `/` | 新建 |
| GET | `/{id}` | 详情 |
| PUT | `/` | 改设置（`project:edit`） |
| DELETE | `/{ids}` | 软删（`project:delete`） |
| GET | `/myProjectContext` | 当前角色、项目权限、K 的偏好 |
| PUT | `/{id}/flowInspections/profile` | 流检查档位 |
| POST | `/{id}/applyAuthTemplates` | 应用模板（I） |
| POST | `/{id}/saveAsAuthTemplate` | 另存为模板（I） |

## 主流程

**新建**

1. 列表点新增，填名称，可选模板。  
2. `POST /project/testProject`。  
3. `insertTestProject` 写项目行；勾了模板时鉴权列先空着。  
4. 插入所有者成员，并建默认环境与用户偏好。  
5. 有模板则 `apply`。  
6. 打开详情，拉 `myProjectContext` 和环境列表。

**改策略**

1. 打开设置抽屉，`GET` 项目详情。  
2. 改并发 / 暂停 / 外联等，`PUT /project/testProject`。  
3. 流检查档位走单独的 `flowInspections/profile`。

软删把 `del_status` 置 1，并 `publishProjectDeleted`。

## 交界

- **D / E / K**：创建时连带写入  
- **H / J**：同表不同列  
- **I**：`templateIds` 只出现在创建入参  
- **N**：`GET /{id}/runHub` 挂在本 Controller  
- **T**：`debug_http_transport` 在抽屉保存，发送逻辑在 T

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新项目策略列 | [TestProject.java](../../qualitest-system/src/main/java/com/qualitest/project/domain/TestProject.java) + Mapper insert/update + 基线 SQL + 设置抽屉 |
| 项目更新接口 | 确认没有写回 `asset_variables` |
| 新建失败 | 看插入顺序：项目 → 成员/环境/偏好 → Apply |
| 详情页权限 | 菜单权与 `myProjectContext` 的 `perms` 是否都接上 |

## 减复杂度

- **留**：`test_project` 一行挂 C/H/J。  
  C 是项目策略，H 是 `auth_profiles`，J 是 `asset_variables`。现在靠更新接口挡住不该写的列。立刻拆表会牵动新建、Apply、设置页读写。先把「谁能写哪列」守住，再考虑拆。

- **拆**：[detail.vue](../../qualitest-ui/apps/web/src/views/project/testProject/detail.vue)、[ProjectSettingDrawer.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ProjectSettingDrawer.vue) 同时装着接口树、调试、环境、鉴权、Token。  
  这些功能不该合并，但也不该挤在一个文件里。改环境要在项目详情里翻，人不敢动。按面板外提后，各模块回自己的文件。

- **留**：详情 `getInfo` 用 `@ps.isMember` 做隔离。  
  项目详情没有单独的 `project:view` 码。菜单权回答「这人能不能打开项目功能」，`isMember` 回答「这人是不是这个项目的成员」。只验菜单权，有菜单的人可能读到别人项目的详情。

- 总表见 [Y-simplify.md](./Y-simplify.md) §3、§4。

## 对照文档

- [project-summary.md](../project-summary.md) §2  
- [business-modules.md](../business-modules.md) §C

## 自测

- [ ] 能指出 `auth_profiles` / `asset_variables` 各自由谁写  
- [ ] 能说出新建项目连带的三张表  
- [ ] 知道设置抽屉里哪些卡片不属于 C
