# E · 测试环境

> 课表第 5 堂。被测 `baseUrl`、环境变量、破坏性还原总闸；跑流排队按环境维度。

## 过完应能回答

1. 文档里的 `baseUrl` 对应表上哪一列？  
2. 现在列表为什么只能看到自己的环境？  
3. 环境串行锁存在 Redis 还是表里？策略开关在哪？

## 拥有的事实

表 **`test_project_env`**。关键列：

| 列 | 含义 |
|---|---|
| `env_url` | 产品口中的 `baseUrl`；UI 文案「前置 URL」 |
| `env_variables` | 环境变量 JSON |
| `allow_destructive_reset` | 破坏性还原总闸，默认关 |
| `share_status` | 表结构有 `share` / `private`；当前 UX 按私有，列表强制按当前 `user_id` 过滤 |
| `user_id` | 环境归属 |

保存时校验 URL 出站白名单；占位 URL 可跳过。变量形状由 [TestProjectVariableEntrySupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectVariableEntrySupport.java) 规范化。

并发**策略**在 C 的 `test_project.run_concurrency_mode`（`serial_by_env` / `parallel`）。**运行时槽位**在 Redis，由 [EnvRunConcurrencyService.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunConcurrencyService.java) 管理，堂 M / N 会再用到。

`allow_destructive_reset` 被 [PluginDestructiveGate.java](../../qualitest-system/src/main/java/com/qualitest/plugin/PluginDestructiveGate.java) 读取：总闸关闭时，存档点类插件的破坏性动作不能做。

## 走读路径

**必读**

1. [TestProjectEnvController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectEnvController.java)
2. [TestProjectEnvServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectEnvServiceImpl.java)
3. [TestProjectEnv.java](../../qualitest-system/src/main/java/com/qualitest/project/domain/TestProjectEnv.java)
4. [TestProjectEnvMapper.xml](../../qualitest-system/src/main/resources/mapper/project/TestProjectEnvMapper.xml)
5. [EnvRunConcurrencyService.java](../../qualitest-system/src/main/java/com/qualitest/project/runhub/EnvRunConcurrencyService.java)
6. [EnvManageDialog.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/EnvManageDialog.vue)
7. [PluginDestructiveGate.java](../../qualitest-system/src/main/java/com/qualitest/plugin/PluginDestructiveGate.java)

**扫一眼**

- [testProjectEnv.js](../../qualitest-ui/apps/web/src/api/project/testProjectEnv.js)
- [PluginEnvSection.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/PluginEnvSection.vue)（环境弹窗里的插件启用，堂 P）
- [RunConcurrencyMode.java](../../qualitest-system/src/main/java/com/qualitest/project/enums/RunConcurrencyMode.java)
- 跑流装配环境：[RunBootstrapMeta.java](../../qualitest-system/src/main/java/com/qualitest/flow/run/RunBootstrapMeta.java) / [FlowRunContextBuilder.java](../../qualitest-system/src/main/java/com/qualitest/flow/context/FlowRunContextBuilder.java)

**先跳过**

- 节点 Handler 内部怎么拼 URL（堂 M）
- 插件 zip 安装（堂 P）

**页面入口**：项目详情工具栏环境选择 +「环境管理」→ [EnvManageDialog.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/EnvManageDialog.vue)。没有独立菜单。

**主要 HTTP**（前缀 `/project/testProjectEnv`）：`/list`、详情、新增、修改、`/reorder`、删除。项目权限码 `env:view` / `env:edit`。

## 主流程

1. 详情打开环境管理。  
2. `GET /list?testProjectId=`（按当前用户过滤）。  
3. 改名称、前置 URL、变量、还原总闸。  
4. `PUT /project/testProjectEnv`。  
5. 发布环境变更 SSE。  
6. 调试 / 跑流读取该环境的 `env_url` 与 `env_variables`；串行模式按环境 id 排队。

## 交界

- **K**：当前选中环境记在用户偏好  
- **C**：并发模式  
- **M / N**：跑流占槽、排队  
- **P**：环境启用插件；还原总闸  
- **I**：模板可种子环境 URL  
- **D**：成员入项时建默认私有环境

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新环境字段 | domain、Mapper、对话框、跑流上下文 |
| 共享环境 | 列表 Mapper 的 `userId` 过滤 + 对话框文案，两处一起改 |
| URL 保存失败 | 白名单与占位规则 |
| 跑流一直排队 | Redis 键与终态是否释放槽（堂 N） |

## 减复杂度

- **留**：并发策略在项目列，运行时槽在 Redis。  
  策略回答「这个项目允不允许并行」；槽回答「这一刻这个 `baseUrl` 上谁正在跑」。策略进环境表会和 URL、变量缠在一起；槽进环境表会让每次占锁都写库。两层都留。

- **收**：`share_status` 还在表里，列表按当前用户过滤，界面写死私有。  
  这是半截功能。读代码的人会以为改这个字段就能共享，列表却不会给别人看。要么删掉共享语义，要么列表和 UI 真按共享做完。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.9。

## 对照文档

- [project-summary.md](../project-summary.md) §2  
- [business-modules.md](../business-modules.md) §E

## 自测

- [ ] 能把 UI 的 `baseUrl` 对上 `env_url`  
- [ ] 知道列表现在按用户过滤  
- [ ] 能区分并发策略列和 Redis 槽位
