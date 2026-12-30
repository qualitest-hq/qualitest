# P · 平台插件

> 课表第 17 堂。zip 安装、项目挂载、环境启用、流内 PluginAction。主仓是宿主；各插件仓的契约看那些仓的 `docs/design.md`。

## 过完应能回答

1. 插件「能用」要同时满足哪几层？  
2. 安装 zip 会不会自动给被测机装 CLI？  
3. 流节点上真正用来调用的字段是什么？

## 拥有的事实

| 表 / 位置 | 含义 |
|---|---|
| `test_plugin_package` | 每个 `plugin_id` 一条当前版本；`manifest_json` 为说明书快照 |
| `test_plugin_project_mount` | 项目挂载，如 bindAlias |
| `test_plugin_env_binding` | 环境是否启用、环境 config |
| 磁盘 `plugins/<pluginId>/` | 说明书原文；发现目录见 `qualitest.plugin.*` |
| `test_plugin_audit` | invoke 与生命周期审计 |

「当前环境可用」的判定入口是 [PluginEnableService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/enable/PluginEnableService.java)：绑定未删且 enabled、包已登记、说明书可解析、hostVersion 接纳宿主。

流节点 type 只有一种 `pluginAction`。节点 data 用 `pluginId` + `paletteNodeId`；`capability` 仅展示。

环境破坏性动作还要过堂 E 的 `allow_destructive_reset`。

## 走读路径

**必读**

1. [PluginHostController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/PluginHostController.java)
2. [PluginPackageInstallService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/install/PluginPackageInstallService.java)
3. [PluginDiscoveryService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/discovery/PluginDiscoveryService.java)
4. [PluginManifest.java](../../qualitest-system/src/main/java/com/qualitest/plugin/manifest/PluginManifest.java)
5. [PluginManifestParser.java](../../qualitest-system/src/main/java/com/qualitest/plugin/manifest/PluginManifestParser.java)
6. [PluginEnableService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/enable/PluginEnableService.java)
7. [PluginInvoker.java](../../qualitest-system/src/main/java/com/qualitest/plugin/invoke/PluginInvoker.java)
8. [EnvExecChannelSupport.java](../../qualitest-system/src/main/java/com/qualitest/plugin/channel/EnvExecChannelSupport.java)
9. [PluginActionNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/PluginActionNodeHandler.java)
10. [PluginProjectMountSaveService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/mount/PluginProjectMountSaveService.java)
11. [platform-plugins.md](../platform-plugins.md)

**扫一眼**

- 卸载、校验和、CLI 版本门、执行通道 Local / ExecAgent
- [PluginRunHookService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/hook/PluginRunHookService.java)（跑流 prepare / finalize）
- [PluginSnapshotSupport.java](../../qualitest-system/src/main/java/com/qualitest/plugin/snapshot/PluginSnapshotSupport.java)（checkpoint）
- [SutPushService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/push/SutPushService.java)（向被测机推 CLI）
- 前端：[pluginHost/index.vue](../../qualitest-ui/apps/web/src/views/project/pluginHost/index.vue)、[plugins.vue](../../qualitest-ui/apps/web/src/views/project/testProject/plugins.vue)、[PluginEnvSection.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/PluginEnvSection.vue)、[PluginProjectMountPanel.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/PluginProjectMountPanel.vue)
- 审计：[TestPluginAuditController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestPluginAuditController.java)、[testPluginAudit/index.vue](../../qualitest-ui/apps/web/src/views/project/testPluginAudit/index.vue)
- 说明书 `ai.tools` → [PluginAiToolCatalog.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/plugin/PluginAiToolCatalog.java)

**先跳过**

- 官方插件仓内部实现
- 插件单测

**页面入口**

- 全站：平台配置 → 插件管理  
- 项目：`/project/testProject/plugins/:testProjectId`  
- 环境：环境管理弹窗里的插件段  
- 画布调色板：`GET /project/pluginHost/uiCatalog` 或环境 UI 投影

**主要 HTTP**（前缀 `/project/pluginHost`）：包列表、install、uninstall、discover、环境 enable/disable/invoke、项目 mounts、sut-push、环境 ui。制品下载 `GET /artifact/{token}` 无 JWT。

## 主流程

**安装 zip**

1. 插件管理上传，`POST /install`。  
2. 校验扩展名与大小，解压并找到 `qualitest.plugin.jsonc`。  
3. 解析说明书，按 `SHA256SUMS` 核对。  
4. 覆盖写入插件目录，登记 `test_plugin_package`。  
5. 记审计。被测机 CLI 仍须另行安装或走 sut-push。

启动或 `POST /discover` 会扫描同一目录。

**流节点调用**

1. 项目挂载；环境启用，挂载字段注入 config。  
2. 跑流绑定环境，Executor 先跑插件 prepare。  
3. 遇到 `pluginAction`，Handler 用 palette 解析能力与参数。  
4. [PluginInvoker.java](../../qualitest-system/src/main/java/com/qualitest/plugin/invoke/PluginInvoker.java)：启用检查、破坏性总闸、CLI ping 版本须与包版本一致。  
5. 有执行通道则走代理，否则本机 CLI。  
6. 无论成败写审计；失败返回 FAILED 步骤。  
7. 跑完 finalize；快照走 checkpoint 钩子。

## 交界

- **D**：`plugin:mount:*`、`env:edit`  
- **E**：环境绑定与还原总闸  
- **M**：节点 Handler 与 Run 钩子  
- **I**：模板只写挂载，不装包  
- **Q / S**：说明书里的 AI 工具，调用仍走 Invoker

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 装包失败 | 说明书文件名、SHA256、大小上限 |
| 节点调不起来 | EnableService → Invoker 门禁 → 通道 |
| 卸包装后图上残留 | 卸载清理图步骤与挂载 |
| 环境页字段对不上 | `GET /env/{id}/ui` 与 [PluginEnvSection.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/PluginEnvSection.vue) |

## 减复杂度

- **留**：包、挂载、环境绑定、节点实参四层。  
  包装的是全站插件会什么；挂载是这个项目用不用；环境绑定是这个 `baseUrl` 开不开；节点实参是这一步传什么。合成一份 config，换环境要改所有流。

- **收**：「能不能调」只问 [PluginEnableService.java](../../qualitest-system/src/main/java/com/qualitest/plugin/enable/PluginEnableService.java)；invoke 只走 [PluginInvoker.java](../../qualitest-system/src/main/java/com/qualitest/plugin/invoke/PluginInvoker.java)。  
  节点、画布调色板若各自读挂载表判断启用，卸包或关环境后仍可能调起来。主仓不要复制各插件仓的业务实现，否则修插件要改两处。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.5。

## 对照文档

- [platform-plugins.md](../platform-plugins.md)  
- [platform-ops-exec-channel.md](../platform-ops-exec-channel.md)  
- [plugin-system-gaps.md](../plugin-system-gaps.md)

## 自测

- [ ] 能按包 / 挂载 / 环境绑定三层说明「为什么调不了」  
- [ ] 知道安装 zip 不等于被测机已有 CLI  
- [ ] 知道节点调用键是 pluginId + paletteNodeId
