# G · 接口入库通道

> 课表第 10 堂。IDEA / MCP 批量导入、按 method+path 幂等合并。Web 接口库手工维护属堂 F。

## 过完应能回答

1. 导入请求怎么知道写进哪个项目？  
2. 已存在的接口再次导入时，测值和脚本怎么合并？  
3. `sync_protected=1` 时会发生什么？

## 拥有的事实

写入堂 F 的 `test_project_api` / `test_project_api_group`。本模块拥有的是**导入规则**，不是第二本接口库。

匹配键：HTTP method + 规范化 path（补前导 `/`、去尾 `/`）。

- 新增：规范化后写入，再 peel 测值。  
- 更新：[ApiImportMergeService.java](../../qualitest-system/src/main/java/com/qualitest/api/service/ApiImportMergeService.java) 合并结构；`request_value` 按字段合并；本地非空前后置脚本保留。  
- `sync_protected=1`：整条跳过。模板预制口默认常为保护。

上传必须带 `auth.mode`。`inherit` 且未给 `authProfileId` 时按 pathPrefix 回填。项目尚无 `auth_profiles` 时，导入可以种子一份通用 Bearer。

结束后刷新 `test_project.api_count`、`last_api_sync_time`，并可能回写流的 `api_health_*`。

Web 没有独立导入页。入口是 IDEA 插件与 MCP 工具 `import_apis`。

## 走读路径

**必读**

1. [ProjectApiController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/api/ProjectApiController.java)
2. [ApiImportServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/api/service/impl/ApiImportServiceImpl.java)
3. [ApiImportMergeService.java](../../qualitest-system/src/main/java/com/qualitest/api/service/ApiImportMergeService.java)
4. [ApiImportConfigPipeline.java](../../qualitest-system/src/main/java/com/qualitest/api/util/ApiImportConfigPipeline.java)
5. [ApiImportMatchSupport.java](../../qualitest-system/src/main/java/com/qualitest/api/util/ApiImportMatchSupport.java)
6. [ApiImportParams.java](../../qualitest-system/src/main/java/com/qualitest/api/params/ApiImportParams.java)
7. [ProjectTokenFilter.java](../../qualitest-framework/src/main/java/com/qualitest/framework/security/filter/ProjectTokenFilter.java)
8. [ImportApisTool.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/flow/ImportApisTool.java)
9. [McpApiImportItemMapper.java](../../qualitest-system/src/main/java/com/qualitest/ai/tools/flow/McpApiImportItemMapper.java)

**扫一眼**

- [RequestConfigImportNormalizer.java](../../qualitest-system/src/main/java/com/qualitest/api/util/RequestConfigImportNormalizer.java)、[ResponseConfigImportNormalizer.java](../../qualitest-system/src/main/java/com/qualitest/api/util/ResponseConfigImportNormalizer.java)、[ApiImportUserConfigSupport.java](../../qualitest-system/src/main/java/com/qualitest/api/util/ApiImportUserConfigSupport.java)、[ImportLegacyNameGuard.java](../../qualitest-system/src/main/java/com/qualitest/api/util/ImportLegacyNameGuard.java)
- 点号分组：[TestProjectApiGroupResolveSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/TestProjectApiGroupResolveSupport.java)
- IDEA 仓上传客户端（工作区 `qualitest-intellij-plugin`，本仓只提供 HTTP）
- [mcp-tool-io.md](../mcp-tool-io.md) 导入字段

**先跳过**

- 模板包 `/project/testProjectTemplate/import`（堂 I）

**主要 HTTP**

- `POST /api/project/importApis`：`@Anonymous` + 项目 Token；入口验 `plugin:api:import`  
- MCP `import_apis`：映射后进入同一 `IApiImportService.importApis`

导入只认当前字段名（如 `headerParams` / [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)）。包内旧名按现行契约映射，不入库。

## 主流程

1. 客户端带 `X-Project-Token` 调用导入。  
2. Filter 只校验 Token、复核成员与 `token:use`，解析出项目 id 与用户 id。导入权在入口用 `@ps.hasTokenPermi('plugin:api:import')` 验。  
3. 预加载项目已有接口，按 method+path 建索引。  
4. 逐条：解析分组、规范化、校验 auth。  
5. 新接口插入；已存在且未保护则 merge 更新。  
6. 刷新项目计数与同步时间，扫描流影响。

用户随后在项目详情接口树里看到结果。

## 交界

- **00 / K / D**：Token 与 `plugin:api:import` / `mcp:api:import`  
- **F**：同一张接口表与 peel  
- **H**：必须带 mode；空鉴权时可种子 Profile  
- **I**：模板种子接口也用同一套 method+path 去重

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 匹配键或 path 规范化 | IDEA 映射、MCP mapper、模板 seed 一起改 |
| 导入冲掉手改测值 | merge 逻辑，禁止整段覆盖 `request_value` |
| 缺 `auth.mode` 仍写入 | 导入校验；IDEA 与 MCP 都应拒收 |
| 401 | Token 滤器；不要把 `/test/*` 挂到 `/api/project` |

## 减复杂度

- **留**：导入规则独立成通道，写入仍是 F 的接口表。  
  导入要回答匹配键、幂等、保护手改测值。这些规则不该写进接口 CRUD。权威仍是 `test_project_api`，导入不是第二本接口库。

- **已收**：IDEA 与 MCP 已进同一 `importApis`。  
  新字段若在 IDEA 映射里加一遍、MCP mapper 再加一遍，两边会漂。空鉴权种子也不要在别处复制，否则导入漏 `auth.mode` 的校验只在一条路上生效。

- 总表见 [Y-simplify.md](./Y-simplify.md)。

## 对照文档

- [mcp.md](../mcp.md)  
- [mcp-tool-io.md](../mcp-tool-io.md)  
- [http-config-and-values.md](../http-config-and-values.md)

## 自测

- [ ] 能说出匹配键和保护开关  
- [ ] 知道 MCP 与 IDEA 进同一套 import 服务  
- [ ] 知道合并时要保留本地脚本
