# D · 项目成员与项目内 RBAC

> 课表第 3 堂。谁能进哪个项目，以及项目内细粒度权限。平台登录账号只用来关联成员。

## 过完应能回答

1. Web 接口上的项目权限在哪一行代码拦住？  
2. 项目权限码目录定义在哪个枚举？角色改了权限，缓存怎么失效？  
3. 成员角色配置页是项目内页面，还是全站配置？

## 拥有的事实

| 表 | 含义 |
|---|---|
| `test_project_member` | 用户 ↔ 项目 ↔ `role_key` |
| `test_project_member_role` | 可配置角色（内置 + 自定义） |
| `test_project_member_role_perm` | 角色拥有的 `perm_code` |

内置角色：`owner` / `admin` / `backend` / `frontend` / `tester`。超管虚拟角色 `sysAdmin` 不入库。`role_key` 不能叫 `sysAdmin`。

`owner` 拥有全部码；`admin` 缺删除项目与转让；其余角色按种子矩阵递减。对照测试：[TestProjectMemberPermSeedMatrixTest.java](../../qualitest-system/src/test/java/com/qualitest/project/enums/TestProjectMemberPermSeedMatrixTest.java)。

权限目录：[TestProjectMemberPerm.java](../../qualitest-system/src/main/java/com/qualitest/project/enums/TestProjectMemberPerm.java)。分组包括项目、成员、接口、流、套件、环境素材、插件挂载、AI、Token、导入、MCP。

权限解析：成员角色 → `listPermCodesByRoleKey`，Redis 键 `project:memberRole:perms:{roleKey}`，约 24h。角色停用或缺失则权限为空。判定方法是 `hasPerm` / `requirePerm`。

前端按钮看 `myProjectContext.perms`，composable 为 [useProjectPerms.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useProjectPerms.js)。

角色管理接口是**全站**配置，不按项目 `requirePerm`。

## 走读路径

**必读**

1. [TestProjectMemberPerm.java](../../qualitest-system/src/main/java/com/qualitest/project/enums/TestProjectMemberPerm.java)
2. [TestProjectMemberRole.java](../../qualitest-system/src/main/java/com/qualitest/project/enums/TestProjectMemberRole.java)
3. [TestProjectMemberController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectMemberController.java)
4. [TestProjectMemberRoleController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectMemberRoleController.java)
5. [TestProjectMemberServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectMemberServiceImpl.java)
6. [TestProjectMemberRoleServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectMemberRoleServiceImpl.java)
7. [testProjectMember/index.vue](../../qualitest-ui/apps/web/src/views/project/testProjectMember/index.vue)
8. [testProjectMemberRole/index.vue](../../qualitest-ui/apps/web/src/views/project/testProjectMemberRole/index.vue)

**扫一眼**

- [ITestProjectMemberService.java](../../qualitest-system/src/main/java/com/qualitest/project/service/ITestProjectMemberService.java) 的 `requirePerm` / `hasPerm`
- [ProjectPermissionService.java](../../qualitest-framework/src/main/java/com/qualitest/framework/web/service/ProjectPermissionService.java)（`@ps`）
- [useProjectPerms.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useProjectPerms.js)
- [testProjectMember.js](../../qualitest-ui/apps/web/src/api/project/testProjectMember.js)、[testProjectMemberRole.js](../../qualitest-ui/apps/web/src/api/project/testProjectMemberRole.js)
- [TestProjectMemberRequirePermTest.java](../../qualitest-system/src/test/java/com/qualitest/project/service/impl/TestProjectMemberRequirePermTest.java)

**先跳过**

- 若依角色菜单页
- 其它业务 Controller（Web 挂 `@ps.hasPermi`；批量删除、条件权限、成员层级仍在方法内调 `requirePerm`）

**页面入口**

- 成员：项目列表「成员」→ `/project/testProject/member?testProjectId=`
- 角色：菜单「项目角色」→ [testProjectMemberRole/index.vue](../../qualitest-ui/apps/web/src/views/project/testProjectMemberRole/index.vue)

**主要 HTTP**

成员前缀 `/project/testProjectMember`：列表、详情、可选用户、新增、改角色、删除（不能删所有者）、导出。

角色前缀 `/project/testProjectMemberRole`：列表、`enabledOptions`、`permCatalog`、CRUD。

## 主流程

**加成员**

1. 成员页选用户和角色，`POST /project/testProjectMember`。  
2. Controller 校验 `member:add`；若赋 `owner` 再要 `project:transfer`。  
3. `insertTestProjectMember`：查重、必要时转让、写入成员行。  
4. 为该用户建默认私有环境与项目偏好；有 `token:use` 则发 Token。  
5. 断言项目仍恰好一名所有者。

**改角色权限**

1. 角色页改勾选，`PUT /project/testProjectMemberRole`。  
2. Service 重写 `role_perm` 并清 Redis。  
3. 之后的 `hasPerm` / `@ps.hasPermi` 与 MCP `tools/list` 读到新码。已连上的 MCP 客户端需重连。角色失去 `token:use` 后，旧 Token 在校验时即失败。

Web 业务请求通常两层：平台菜单 `@ss.hasPermi`，再项目 `@ps.hasPermi`。资源改删按库中所属项目验。

## 交界

- **C**：建项插入所有者；转让改 `test_project.owner_id`  
- **K**：入项发 Token；失 `token:use` 清 Token  
- **E**：入项建默认环境  
- **几乎所有业务模块**：API 门禁用本模块权限码  
- **S**：MCP 工具范围由 `hasPerm` 的 `mcp:*` 推导

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新项目权限码 | 枚举 + 种子 SQL + 角色页目录（跟枚举）+ Controller `@ps.hasPermi` + 前端 `has('code')` |
| 改角色权限不生效 | Redis 是否 evict |
| 转让 / 删成员 | 必须保持一名 owner；不能删 owner |
| 自定义角色 | 成员表存的是 `role_key` |

## 减复杂度

- **留**：平台菜单权与项目权限码两层。  
  菜单权决定能不能进「测试项目」这组页面。项目权限码决定进了某个项目之后能不能改流、管成员。并成一层后，要么所有有菜单的人都能改所有项目，要么没有项目角色的人连列表都进不去。

- **已收**：判定只走 `hasPerm` / `requirePerm`；Web 挂 `@ps.hasPermi`，MCP 与开跑 Service 显式调用同一判定。  
  新权限仍只加枚举 + `@ps.hasPermi`（或入口内 `requirePerm`）+ 前端 `has`。某入口自己写「是不是 owner」，改角色目录时那一处不会跟着变。

- 总表见 [Y-simplify.md](./Y-simplify.md) §4。

## 对照文档

- [business-modules.md](../business-modules.md) §D、§S  
- [mcp.md](../mcp.md)

## 自测

- [ ] 能说出 `hasPerm` / `requirePerm` 的解析链  
- [ ] 能区分平台菜单权与项目权限码  
- [ ] 知道加成员会顺带建环境和偏好
