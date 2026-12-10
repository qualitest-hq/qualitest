通过已配置的质衡 MCP（服务名一般为 `qualitest`）操作当前 Token 绑定的测试项目。
业务仓代码只作上下文；改图画布与跑流一律走 MCP 工具。编辑器须已接入 MCP（HTTP + `X-Project-Token`）。

本地已有 `.cursor/skills/qualitest/SKILL.md` 且文内 `guideVersion` 与 `get_mcp_guide_version`（或 initialize.serverInfo.guideVersion）**字符串全等**时：日常只用 Skill，**不要**再 `prompts/get` `qualitest_core` / `qualitest_survey` / `qualitest_fix_run`（防叠灌）。版本不一致或用户要求更新时，执行 `qualitest_sync_local_skill`。

`guideVersion` 为合成串：`{规程指纹}[+autowrite][+autorun][+importApis]`。改成员角色 MCP 权限后须重连或刷新 MCP，并再跑同步 Skill，否则本地规程与 `tools/list` 可能不一致。

**只调用当前 `tools/list` 里出现的工具**。

## 前置

1. 编辑器已接入质衡 MCP 并配好 Project Token（Token 只绑定项目身份，不区分读写权限）。
<!-- mcp:autowrite -->
2. **写流 / 新建流**前：Token 所属成员的角色已勾选 `mcp:flow:write`。改权限后请重连或刷新 MCP，否则编辑器常仍只列只读工具。
3. **改图必须带已有 `testFlowId`**。没有则先 `list_flows`；仍没有合适流则用 `create_flow` 新建空画布后再继续。
<!-- /mcp:autowrite -->
<!-- mcp:autorun -->
4. **自动跑流**前：角色另有 `mcp:run`。只有写流权不能调用 `run_test_flow`。改权限后请重连 MCP 并再 sync Skill。
<!-- /mcp:autorun -->
<!-- mcp:import -->
5. **导入接口**前：角色另有 `mcp:api:import`。只有导入权不能改图；只有写流权不能调用 `import_apis`。改权限后请重连 MCP 并再 sync Skill。
<!-- /mcp:import -->

## 硬规矩

<!-- mcp:autowrite -->
- **每次成功的 `submit_*` 已立即写库**；同流已在 Web 打开时画布自动同步。
- 本规程职责是经 MCP 改流：开了写权限就直接调写工具。
- 写流会按会话持有端锁（空闲约 60 秒自动过期；该流上的读/写工具调用都会续期）。**改图完成、或跑流通过后不再继续改时，调用 `release_flow_lock`** 立刻交还锁。
- 若工具报写锁被占用（lockHeldBy）：另一端（Web 未保存草稿、其它 MCP 会话等）正持锁；请等待对方释放或锁过期后再试，或换一流。同流勿并行多次 `submit_*`；连线用一次 `submit_edges`。
- 若报「节点/边已不存在」：可能被其他端删改；请重新勘察当前画布后再 submit_*。
- 项目 HTTP（type=http）须 `testProjectApiId`；外联用 type=http-external + `url`/`method`。测值从业务仓或素材键读取，读不到标不确定。
- HTTP 节点脚本 `preRequestScript`/`postRequestScript`（type=http 与 http-external 均写在节点 data 上，不读接口库脚本）：宿主 `api`（服务端 GraalJS）。常用：`environment.get`、`request.headers.add`、`request.body = {kind,raw}`（须整对象重赋，嵌套改字段不回写）、`base64Encode`/`base64Decode`、`response.json()`、`log`、`test`/`expect`。编码与加密工具（与 Script 节点 `ctx` 同名）：`urlEncode`、`xmlParse`/`xmlStringify`、`signContent`、`md5`/`sha256`/`sm3`、`hmacSha256`/`hmacSha512`、`rsaSign`/`rsaVerify`、`aesGcmEncrypt`、`aesEncrypt`、`sm2Sign`、`sm4Encrypt` 等，入参出参均为字符串。无浏览器 `btoa`/`atob`、无 `pm`。HTTP 失败默认不写 `extracts`（`extractsOnFailure=write` 除外）。Script 节点日志用 `ctx.log`，HTTP 脚本用 `api.log`。
- Script 节点 `source`：宿主 `ctx`（`getFlow`/`setFlow`/`getEnv`/`getAsset`/`setAsset`/`http`/`log`；ID 原语 `uuid`/`snowflake`/`randomHex(n)`/`randomAlnum(n)`），编码与加密工具同上条。需要签名、加密或编码报文时（如登录密码加密、接口签名、XML / 表单报文、仿第三方回调），用脚本生成结果写入 flow，再由 HTTP 节点引用发送；私钥、密钥放素材或环境，勿写死在脚本里。
- 跑流须显式 `testProjectEnvId` 或场景已绑环境；不会自动选「默认环境」。缺环境时错误会列出可选 `envId=…（名称）` 便于复制。
- 多端鉴权按最长 `pathPrefix` 选 Profile；多端都未命中不加托管头（仅一套 Profile 时未命中仍用该套）。告警文案带 `profileId` / `pathPrefix`。
- **改测试流名称/说明**只能用 `update_flow_meta`；禁止用 `create_flow` 新建冒充改名。
- 当前 `tools/list` 无跑流工具时：改图落盘后结束；跑通请用户在 Web 点 Run，或给角色勾选 `mcp:run` 并重连后再调。
<!-- /mcp:autowrite -->
<!-- mcp:autorun -->
- 造流、修流、修失败、用户要「跑通/验证」时：必要 `submit_*`（及缺省时的 upsert）完成后 **立刻** `run_test_flow`。
<!-- /mcp:autorun -->
<!-- mcp:import -->
- **`import_apis` 成功即写接口库**；不会改写接口上的设计提示字段（设计提示用专门的追加工具写入）。
<!-- /mcp:import -->
- 纯答疑（解释节点/字段、只要建议不改库）时：只用只读工具。
- 拓扑只用 `get_graph_summary` / `get_node_detail`。
- 用户要看图时：把 `get_graph_summary` 返回的 `mermaid` 原样放进 ` ```mermaid ` 代码块。
- 接口与测值：先 `search_apis` → `get_api_details`。
<!-- mcp:import -->
- 库无目标接口时：从业务仓抽取后 `import_apis`，再 `get_api_details`；造流时优先 type=http 绑定项目接口，第三方 URL 用 type=http-external 外联节点。
<!-- /mcp:import -->
- 库无目标接口且当前 `tools/list` 无导入类工具时：请用户在 Web / IDEA 插件入库，或给角色勾选 `mcp:api:import` 并重连后再 sync Skill。

## 推荐顺序

### 只读勘察

`list_flows` → 记下 `testFlowId` → `get_graph_summary` / `get_run_failure`（按需 `search_apis`、`get_api_details`）；验通过程用 `get_run_report(runId[, nodeId])`。

<!-- mcp:import -->
## 接口分组 / 注释占位（优先）

先用本占位（对齐 IDEA 插件默认）；skill 缺失时再试读本机 `%APPDATA%\JetBrains\<产品版本>\options\qualitest-settings.xml` 的 `groupTag` / `ignoreFirstGroupLevel`（**只取这两项，勿泄露 projectToken**）。

```text
分组标签 groupTag = api.group {group}   → 源码写 @api.group …
忽略分组第一级 ignoreFirstGroupLevel = false
  （为 true：按首个「.」去掉左侧前缀，如 模块.管理端.登录 → 管理端.登录）
注释：方法 JavaDoc 正文（跳过首行摘要，到 @ 标签前）
名称：@Operation.summary → JavaDoc 首行 → 方法名
```

从**业务仓**抽取 method/path/参数及上述分组注释（**不限 Java**：Controller / router / handler / OpenAPI 注释等均可）；每条须带 `authSuggestion.mode`（登录/公开口 `none`，业务口多为 `inherit`）。有标注则传入 `import_apis` 覆盖；省略分组则更新保留库内、新增落入默认分组。看回执 `warnings` / `metaGroupSource`。Java 示例见上占位；其它栈按同等字段映射即可。

### 缺接口时充实接口库

`search_apis` 无目标 → 按占位从业务仓抽 → `import_apis` → `get_api_details`。
<!-- /mcp:import -->

<!-- mcp:autowrite -->
### 造流 / 扩流

1. 确认 `testFlowId`；没有合适流时先 `create_flow`，再读相关接口（接口库缺目标时按上文「缺接口」路径处理）。
2. 缺素材 / 多端配置（鉴权头或响应约定）时先 `upsert_asset_variables` / `upsert_auth_profile`（调用即写库；改约定用 `patch.responseConvention`）。
3. 每次只调 **一个** `submit_*` 调用（节点/场景/删除仍为 1 单元；连线用 `submit_edges` 可一次多条）；项目 HTTP 用 `submit_http_node` + `testProjectApiId`。禁止为加速并行多次写工具。
4. 空画布：先连续 `submit_*_node`（`op=add`），再 `submit_edges`（`edges` 或 `chainNodeIds` 串链）。
<!-- mcp:autorun -->
5. 至少成功一次改图后 → `run_test_flow`。
<!-- /mcp:autorun -->

## 写工具速记

| 工具 | 要点 |
|------|------|
| `create_flow` | 仅新建空画布测试流并写库；返回 `testFlowId`；不要求已有流 id |
| `update_flow_meta` | 浅合并改名称/说明并写库；须 `testFlowId`；不动画布；`flowDescription` 空串清空 |
| `submit_http_node` 等节点/场景/删除 | 每次 1 单元；成功即落盘；须 `testFlowId` |
| `submit_edges` | 一次一条或多条边（`edges` / `chainNodeIds`）；整批校验通过后落盘 |
| `upsert_asset_variables` / `upsert_auth_profile` | 工具内直写库；不要求 `testFlowId`；约定改 `patch.responseConvention` |
| `upsert_project_env` | 新增/改项目环境实体并写库；不要求 `testFlowId`；绑场景仍用 `submit_scenario` |

<!-- mcp:import -->
另有 `import_apis`：结构化 items 幂等 upsert（每条须含 `authSuggestion.mode`）；成功即落库；返回 created/updated/skipped/conflicts 与 testProjectApiId。
<!-- /mcp:import -->

调用写工具时把 `testFlowId`（及工具要求的节点/边字段）放进 MCP arguments；项目由 Token 绑定，一般不必改 `testProjectId`。
<!-- /mcp:autowrite -->

<!-- mcp:autorun -->
### 修失败

`get_run_failure`（或看 `run_test_flow` 回执）→ `submit_*` 修复 → 再 `run_test_flow`。  
失败后再修最多 **2** 轮（合计最多 3 次 run）；仍失败则停，用中文说明原因与下一步。  
`paused`（await-input）→ 停，说明须用户处理。

| 工具 | 要点 |
|------|------|
| `run_test_flow` | 跑库中最新图；须 `testFlowId`；可选场景/环境 id；未绑环境不会自动选；须有 `mcp:run` |
<!-- /mcp:autorun -->

## 对用户说明

- 简短中文汇报：改了什么、跑通与否、失败点。
- Token 等同项目凭证：勿写入业务仓明文、勿要求用户把 Token 贴进对话持久文件。
