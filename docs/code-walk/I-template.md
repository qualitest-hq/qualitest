# I · 项目模板

> 课表第 12 堂。建项种子与可导出模板包。Apply 之后，项目只认自己的接口表、流、鉴权列。

## 过完应能回答

1. 模板表里有哪些 JSON 列？  
2. Apply 时同名端、已有 method+path、同名流分别怎么处理？  
3. 模板流画布保存的是模板行，还是项目里的 `test_flow`？

## 拥有的事实

表 **`test_project_template`**。JSON 列包括：`auth_profiles`、`template_apis`、`template_envs`、`template_assets`、`template_flows`、`template_plugin_mounts`。

`auth_profiles` 至少一条，可含 `credential` 捷径；该捷径**不**写入项目 `auth_profiles`。托管头派生顺序：条上已写全 → `credential` → 按素材从登录流 extracts 派生 → 仍不全则拒收该条。

管理端 CRUD：新增时 `templateFlows` 强制空，修改时保留库内流；包导入和另存才允许写流。

Apply 写入：

| 目标 | 幂等 |
|---|---|
| 项目 `auth_profiles` | 同名端跳过 |
| `test_project_api` | method+path 已有则不插入 |
| `test_flow` | 同名流跳过；HTTP 节点里的作者期 apiId 换成项目 apiId |
| 环境 / 素材 | URL 占位、同 key 素材不覆盖 |
| 项目插件挂载 | 只写挂载表，不安装插件包 |

作者期与项目期是双轨：未 Apply 看模板 JSON；已 Apply 看项目表。画布 `canvasMode=template|project`。

## 走读路径

**必读**

1. [TestProjectTemplateController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/project/TestProjectTemplateController.java)
2. [TestProjectTemplateServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectTemplateServiceImpl.java)
3. [ProjectAuthTemplateApplyService.java](../../qualitest-system/src/main/java/com/qualitest/project/support/ProjectAuthTemplateApplyService.java)
4. [PrefabricatedTemplateExtrasSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/PrefabricatedTemplateExtrasSupport.java)
5. [ProjectTemplatePackService.java](../../qualitest-system/src/main/java/com/qualitest/project/support/templatepack/ProjectTemplatePackService.java)
6. [ProjectTemplateFullPackCodec.java](../../qualitest-system/src/main/java/com/qualitest/project/support/templatepack/ProjectTemplateFullPackCodec.java)
7. [ProjectTemplateFromProjectService.java](../../qualitest-system/src/main/java/com/qualitest/project/support/templatepack/ProjectTemplateFromProjectService.java)
8. [TestProjectTemplate.java](../../qualitest-system/src/main/java/com/qualitest/project/domain/TestProjectTemplate.java)
9. [testProjectTemplate/index.vue](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/index.vue)
10. [TemplateFlowCanvasView.vue](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/TemplateFlowCanvasView.vue)
11. [project-template.md](../project-template.md)

**扫一眼**

- 模板页预制面板、[templateForm.js](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/utils/templateForm.js)、[prefabApiWorkbench.js](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/utils/prefabApiWorkbench.js)、[templateFlowDraftStore.ts](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/stores/templateFlowDraftStore.ts)
- 项目侧：设置抽屉勾选、[SaveAsAuthTemplateDialog.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/SaveAsAuthTemplateDialog.vue)
- schema：[project-template.schema.json](../../qualitest-system/src/main/resources/project-template/project-template.schema.json)
- 预制接口 overlay 复用堂 F 的 [applyRequestValueToStructure.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/applyRequestValueToStructure.js)

**先跳过**

- AI 子流模板 [subflow-templates/](../../qualitest-system/src/main/resources/ai/subflow-templates)
- LLM `provider-templates`

**页面入口**

- 菜单「项目模板」→ [testProjectTemplate/index.vue](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/index.vue)  
- 预制流画布：`/project/template-flow/:templateId/:flowIndex`  
- 新建项目勾选模板；设置抽屉「从模板添加」；另存为模板

**主要 HTTP**（前缀 `/project/testProjectTemplate`）：列表、启用列表、CRUD、clone、schema、validate、import、export。Apply / 另存挂在 `/project/testProject/{id}/applyAuthTemplates` 与 `saveAsAuthTemplate`。

## 主流程

**Apply**

1. 勾选启用模板，`POST applyAuthTemplates`。  
2. 读模板 `auth_profiles`，派生托管头。  
3. 按端名跳过合并进项目。  
4. 种子接口（分组解析 + method+path 去重）。  
5. 每套模板再种子流、环境、素材、插件挂载。  
6. 返回非致命 warnings（例如插件包未登记仍写了挂载）。

**新建项目**：先插项目（勾了模板则鉴权列先空），默认环境建好后再 Apply。

模板画布：接口结构可写回草稿 `templateApis`；流图在画布页的落盘规则以模板页实现为准，作者期真相仍在模板行。

## 交界

- **H**：模板是鉴权冷启动种子  
- **F / G**：预制口进接口库；业务全量接口仍走导入通道  
- **J / E**：种子素材与环境  
- **P**：只挂载，不装包  
- **C**：创建参数 `templateIds`

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 包形状 | schema + [ProjectTemplateFullPackCodec.java](../../qualitest-system/src/main/java/com/qualitest/project/support/templatepack/ProjectTemplateFullPackCodec.java) + [templateForm.js](../../qualitest-ui/apps/web/src/views/project/testProjectTemplate/utils/templateForm.js) |
| Apply 重复插入 | 各目标的跳过规则 |
| CRUD 把流写丢/写进 | `templateFlows` 在 insert/update/pack 的允许开关 |
| 登录流 apiId 对不上 | Apply 时的雪花 remap |

## 减复杂度

- **留**：模板轨与项目轨。  
  Apply 之前模板是底稿；Apply 之后项目要能自己改。共用权威的话，改模板会改到已上线项目。Apply 是一次拷贝，之后两边各自改。

- **拆**：[ProjectAuthTemplateApplyService.java](../../qualitest-system/src/main/java/com/qualitest/project/support/ProjectAuthTemplateApplyService.java) 一次写鉴权、接口、流、环境、素材、插件挂载。  
  Apply 只该回答「按什么顺序种」。每类种子的跳过规则应回到 H/F/L/E/J/P 自己的函数，否则改流 remap 要在鉴权 Apply 文件里找。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.2、§3。

## 对照文档

- [project-template.md](../project-template.md)  
- [project-summary.md](../project-summary.md) §5.1

## 自测

- [ ] 能列出 Apply 写入的目标表  
- [ ] 能说出三类跳过规则  
- [ ] 知道 Apply 之后项目不再读模板行当运行权威
