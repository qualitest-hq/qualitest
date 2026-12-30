# MCP 接入（以 Cursor 为例）

质衡通过 **Streamable HTTP** 暴露项目级 MCP 服务，供 **支持 MCP 的 AI 编辑器 / Agent**（Cursor、VS Code 生态、Claude Code 等）查询本项目的接口、测试流与 Run 现场。  
下文配置以 **Cursor `mcp.json`** 为例；其它客户端只要支持同协议的 HTTP MCP + 自定义 Header，即可按同等字段接入。  
**默认只读**。写流 / 跑流 / 导接口由**项目成员角色权限**决定（`mcp:read` / `mcp:flow:write` / `mcp:run` / `mcp:api:import`，在「成员角色」配置）。Token 只绑定项目身份。无写流权限时改画布请走 Web 端 AI 面板（**Staging → 确认 → 保存**）。有 `mcp:flow:write` 时，写工具成功即落库，**不经 Staging**（与流契约 §7.2 例外一致）。

English: [mcp.en.md](./mcp.en.md)

工具入参/出参、IDEA 导入对照、SSE payload → **[mcp-tool-io.md](./mcp-tool-io.md)**（本文只讲权限与场景）。

---

## 0. 开了写流和跑流，能少干哪些活？

默认 MCP **只能看**（列流、看拓扑、看失败现场）。给角色勾上对应 MCP 权限后，Agent 才能改图、才能跑：

| 成员权限 | 人话 | Agent 实际做的事 |
|:-----|:-----|:-----------------|
| **`mcp:flow:write`（写流）** | 让 Cursor **帮你搭 / 改测试流**，不用手拖画布 | `create_flow` 建空流，再按步 `submit_*` 加节点、断言、连线；**成功就写库**。开了写流同时就能 `upsert_asset_variables` 改素材、`upsert_auth_profile` 改登录配置、`upsert_project_env` 改环境 |
| **`mcp:run`（跑流）** | 让 Cursor **帮你点运行**，不用切回浏览器 | `run_test_flow` 跑库里最新那张图；挂了用 `get_run_failure` 把失败步骤拉回对话里修 |
| **`mcp:api:import`（导接口）** | 让 Cursor **从业务仓抽接口入库** | `import_apis` 幂等写入接口库 |

只有写流：能造图，跑还得回 Web 点。写流 + 跑流都有：同一句对话里就能「造完 → 跑通 → 挂了再修」。

### 写接口的人（后端）

改完一个 Controller / Handler，以前常是：开 Postman 改路径 → 复杂场景还要手拖节点。现在可以：

1. 在 Cursor 里直接说「登录拿 token → 调这个新接口 → 断言 200」  
2. Agent 写流并（开了跑流的话）当场跑  
3. 挂了看失败步骤，同一对话改断言 / 参数再跑  

少切工具；复杂链路不用自己点满属性面板。落的是平台上的图（可协作、可切环境），不是往业务仓塞一份难 review 的脚本。

### 写页面的人（前端）

联调时卡点多半是：**页面调不通，不知道是前端拼错了，还是后端链路 / 鉴权就没通。** MCP 帮你把「接口链路」从浏览器旁路里拆出来验：

1. **先问清链路上有没有现成流** — `list_flows` / 看拓扑，避免自己再造一份重复用例  
2. **页面依赖的登录 → 列表 → 提交**，让 Agent 按同样顺序写流并跑一遍 — 通了再查前端请求头 / 参数；不通就知道锅在服务端哪一步  
3. **接口清单从业务仓抽进项目**（角色有 `mcp:api:import`）— `import_apis` 不限 Java；前端仓里的 OpenAPI、router、fetch 封装都能当上下文  
4. **401 / 业务码对不上时** — 跑流看失败现场，比只盯 Network 面板少猜一轮  

一句话：**写流 = 帮你搭编排；跑流 = 帮你点运行。** 后端少离开 IDE 自测；前端少在「页面 ↔ Postman ↔ 猜后端」之间空转。

---

## 1. 准备

1. 登录质衡 → 打开目标 **测试项目** → **项目设置**，生成 / 复制 **Project Token**（刷新后旧 Token 立即失效）。
2. 同页「Cursor MCP」卡片可一键复制完整 `mcp.json` 片段；也可按下方模板手写。
3. （可选）在 **成员角色** 为 Token 所属成员勾选 MCP 项目权限：`mcp:flow:write`（写流）、`mcp:run`（跑流）、`mcp:api:import`（导接口）；通常还要有 `mcp:read`。
4. 改角色权限后**必须重连或刷新 MCP**，否则编辑器常仍只列旧工具列表（服务端不主动推送工具列表变更）。
5. （可选）顶栏「MCP 造流 Agent 规程」：弹窗按编辑器切换（Cursor / Claude Code / Copilot / Windsurf / Continue / Trae / AGENTS.md），复制后保存到对应规则文件；也可在已接 MCP 的编辑器里用示例「同步/更新本地 Skill」从 Prompt 生成带 `guideVersion` 的 Cursor Skill。

本地开发默认后端：`http://127.0.0.1:8800`。  
Compose 全栈经 Nginx 时，把 `url` 改成浏览器能访问到的 API 根（常见为 `http://localhost:5180/api/project/mcp`），以项目设置里生成的为准。

---

## 2. Cursor `mcp.json`

把下列内容合并进 Cursor 的 MCP 配置（用户级或项目级均可）。`X-Project-Token` 换成真实 Token。

```jsonc
{
  "mcpServers": {
    "qualitest": {
      "url": "http://127.0.0.1:8800/api/project/mcp",
      "headers": {
        "X-Project-Token": "<YOUR_PROJECT_TOKEN>"
      }
    }
  }
}
```

| 字段 | 说明 |
|:-----|:-----|
| `url` | MCP 端点，路径固定为 `/api/project/mcp`（无尾斜杠） |
| `headers.X-Project-Token` | 项目 Token；只绑定项目身份（读写由该成员角色的 `mcp:*` 权限控制），按最小权限发放 |

配置生效后，在 Cursor Agent / Chat 中应能看到名为 `qualitest` 的 MCP 服务器及其工具列表。

---

## 3. 工具（摘要）

### 3.1 默认只读（始终可用）

MCP 侧默认 **18** 个只读工具（相对 Web AI 面板：多 `list_flows` / `get_flow` / `get_mcp_guide_version`）。

| 工具 | 用途 |
|:-----|:-----|
| `list_flows` | 按关键词列举本项目测试流摘要 |
| `get_flow` | 读单条流完整 `graphJson`（浏览拓扑优先用下面两个） |
| `get_graph_summary` / `get_subflow_detail` | 拓扑摘要、子流结构；`get_subflow_detail` 含 `suggestedInputs`（按 inSeed）；子流交付见 `nodes.<id>.out`；`get_graph_summary` 另含 `mermaid`（flowchart 正文，供 Cursor 预览） |
| `get_flow_meta` | 全部 scenario-entry 场景摘要（含 inSeedKeys、entryNodeId） |
| `get_node_detail` / `get_edge_detail` / `get_scenario_detail` | 单个节点 / 边 / 场景配置 |
| `get_run_failure` | 失败 Run 的步骤现场（修失败） |
| `get_run_report` | Run 过程报告（含通过步）；无 `nodeId` 时间线，有 `nodeId` 直出该步明细 |
| `get_flow_api_health` | HTTP 节点绑定 / API 语义健康告警 |
| `search_apis` / `get_api_details` | 查项目接口（详情支持一次传多个 id） |
| `list_project_envs` | 环境列表 |
| `list_asset_variables` | 项目素材库 key/字段名，不含明文 |
| `list_project_auth_profiles` | 项目鉴权 Profile 摘要（无密钥明文） |
| `list_subflow_templates` | 平台子流模板 |
| `get_mcp_guide_version` | 造流规程合成 `guideVersion`（内容指纹 + 可选 `+autowrite`/`+autorun`/`+importApis`）；与本地 Skill 字符串全等则未过期 |

典型勘察顺序：`list_flows` → 记下 `testFlowId` → `get_graph_summary` / `get_run_failure`；验通过程用 `get_run_report`。

### 3.2 Prompts / Resources（规程下发）

握手 `initialize` 声明 `prompts` 与 `resources`；`serverInfo.guideVersion` 与 `get_mcp_guide_version` 同值（均为合成串）。

`guideVersion` 格式：`{CORE+SURVEY+FIX_RUN 源文指纹 12 位}[+autowrite][+autorun][+importApis]`。改成员角色 MCP 权限后后缀会变，须重连 MCP 并再 sync Skill。

`prompts/get` / `resources/read` / 本地 Skill 正文均按当前成员 MCP 门控裁剪（无导接口权则无 `import_apis` 段；无写流权则无 `submit_*` 等；无跑流权则无立刻 `run_test_flow` 规程）。

| Prompt | 用途 |
|:-------|:-----|
| `qualitest_core` | 造流 / 修流硬规矩（与 Resource `qualitest://docs/core` 同源，已按成员 MCP 门控裁剪） |
| `qualitest_survey` | 只读勘察推荐顺序 |
| `qualitest_fix_run` | 修失败 + 最多再修 2 轮（无写流权时无写流步骤） |
| `qualitest_sync_local_skill` | 安装或更新 `.cursor/skills/qualitest/SKILL.md`（先比合成 guideVersion，全等则停止） |

- **不关闭** `prompts/list`：目录始终可见，以便服务端规程变更后再次 sync。
- 本地 Skill 已带相同 `guideVersion` 时：日常只用 Skill，勿再 `prompts/get` 三条正文（防叠灌）。
- 顶栏「复制规程」可带当前路由 `testProjectId` 按成员 MCP 门控裁剪；未进入项目时为只读门控。

### 3.3 MCP 自动写工具（须成员权限 `mcp:flow:write`）

有写流权限时 `tools/list` 追加：`create_flow`、`update_flow_meta`、全部 `submit_*`、`upsert_asset_variables`、`upsert_auth_profile`、`upsert_project_env`（**不含** `run_test_flow`）。

- **每次成功 `submit_*` 立即写库**（跳过 Web Staging）；同流已在 Web 打开时画布自动同步。
- 改名称/说明/分组用 `update_flow_meta`（成功即落库；不改节点/边/场景）。禁止用 `create_flow` 新建冒充改名。
- 子流节点：`submit_subflow_node` 可配 `inputs`（父→子）、`alwaysRun`。子流定稿挂父 `nodes.<子流节点id>.out`（由子图 `subflow-return` 或入口 `fallbackOut`）。`asset`/`env` 同 Run 共享。
- 无合适流时可先 `create_flow` 拿 `testFlowId`；改图须带已有 `testFlowId`。
- 若 Web 本地有未保存修改或未决 Staging，会提示「放弃本地并拉取」，不会静默覆盖。
- 无写流权限时调用写工具会得到明确拒绝文案。
- 若写工具返回 `lockHeldBy`：通常是 Web 有未保存的**内容**草稿（非仅排版/拖坐标）正占写锁；按 `hint` 等待用户保存或放弃本地改动后再试，或换一流。同流并行多次 `submit_*` 也会互斥，连线请用一次 `submit_edges`，勿并发。
- MCP 增量写库不走客户端 `graphRevision` CAS；若引用的节点/边已被他端删除，回执会提示引用缺失，请重新勘察画布后再 `submit_*`。

### 3.4 MCP 自动跑流（须成员权限 `mcp:run`）

有跑流权限时追加 `run_test_flow`：跑库中最新图；须显式 `testFlowId`。未绑环境不会自动选。工具列表里跑流通常与写流一并出现（门控快照要求写流已开时才挂跑流工具）。

### 3.5 MCP 导入接口（须成员权限 `mcp:api:import`）

有导接口权限时追加 `import_apis`：将结构化 `items[]`（method、path、name、**`authSuggestion.mode` 必填**（`none`/`inherit`/`override`）、参数摘要等）按 HTTP 方法 + 规范化 path 写入本项目接口库（已存在则更新，不存在则新增），成功即落库；缺 mode 拒收。回执含 created/updated/skipped/conflicts 与 `testProjectApiId`。**任意语言栈**均可：由 AI 从业务仓（Controller / router / OpenAPI 注释等）抽取后调用即可，不依赖 IDEA / Java。本权限不影响写流；IDEA 插件按免登注解自判并上传 mode，同样缺 mode 拒收。JSONC 与 IDEA 字段对照见 [mcp-tool-io.md §3](./mcp-tool-io.md)。

---

## 4. 示例提问

在 Cursor 里直接问即可（模型会调 MCP 工具）。建议先让 AI `list_flows`，再带上具体 `testFlowId`。

**① 这个项目里有哪些测试流？**

```text
用 qualitest MCP 的 list_flows 列出当前项目的测试流（可按名称搜「登录」），返回 testFlowId 和名称即可。
```

**② 这条流大概长什么样？**

```text
testFlowId 用 <上一步拿到的 id>。
用 get_graph_summary（或 get_subflow_detail）说明：有哪些节点、主路径怎么走、关键断言在哪。
拓扑用 get_graph_summary / get_node_detail。
```

**③ 上次跑挂在哪？**

```text
同一个 testFlowId。调用 get_run_failure，总结失败步骤、断言/HTTP 错误信息，
以及建议我下一步在画布上改哪里（只给建议）。
```

**④ 多端登录子流（须有写流权限；跑通另需跑流权限）**

```text
用 qualitest MCP 按当前项目多端 Profile，各造一条「探活再登录」登录子流（如管理端 + 客户端）：
1. list_project_auth_profiles、list_asset_variables、search_apis（各端登录口与探活口）。缺素材键时 upsert_asset_variables（管理端 adminAuth：username/password；客户端 clientAuth：mobile/password）。无 Profile 时先说明须在项目设置从模板添加，或 upsert_auth_profile。
2. 每端 create_flow 一条（名称带端别，如「管理端登录」「客户端登录」）。图：Condition(凭证 exists)→探活 HTTP（successCheck.status: {mode:whitelist, successValues:[200,401,403]} + successCheck.bizCode.mode=off）→Condition(http.status=200 且 http.expectedMatch=true)；探活成功 IF 无出边，ELSE 连登录；登录 extracts 写入该端 headerValueTemplate 引用的 asset.*（两端禁止同一凭证键）。接口 expectedResponseKind（默认 json）挂在 responseConfig；跑流对照实际 body。可先 list_subflow_templates；有合适平台/项目模板则按其骨架造或挂子流。
3. 有跑流权限则对各流 run_test_flow 验证；回报各流 testFlowId 与端别。
```

**⑤ 同步 / 更新本地 Cursor Skill**

```text
用质衡 MCP 执行 qualitest_sync_local_skill（安装或更新本地 Skill）：
1. 先 get_mcp_guide_version，记下服务端 guideVersion（合成串：指纹[+autowrite][+autorun][+importApis]）。
2. 若业务仓已有 .cursor/skills/qualitest/SKILL.md 且文内 guideVersion 与服务端字符串全等：停止；勿再 get 正文。
3. 否则 prompts/get qualitest_core（正文已按当前成员 MCP 门控裁剪）；写入 SKILL.md = Cursor frontmatter（含 guideVersion）+ CORE 正文。
4. 之后日常造流只靠本地 Skill；仅当 version 不一致（含改角色 MCP 权限导致后缀变化）或我明确要求更新时再跑本流程。改权限后须先重连 MCP 再 sync。
```

---

## 5. 安全与限制

- Token 等同项目凭证：勿提交进 Git / 截图外传；泄露后立即在项目设置刷新。
- MCP **默认只读**；写流 / 跑流 / 导接口由成员角色 `mcp:*` 控制（不由 Token「权限」区分）。落盘规则见 [ai-staging.md](./ai-staging.md)。卡住见 [faq.md](./faq.md)。
- 无 MCP 写流权限时：顶栏「MCP 造流 Agent 规程」可复制单功能 / 整项目提示词贴到 Cursor，汇总短提示后再贴回 Web 造流。
- 靶场联调、自然语言造流示例见：[qualitest-demo-mall · AI 提示集](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md)。
- IDEA 同步后：登录/公开口应带免登注解（默认认 `Anonymous`），插件会上传 `auth.mode=none`；若注解漏标成 `inherit`，运行会误补托管 Bearer。

---

## 6. 排障

| 现象 | 排查 |
|:-----|:-----|
| Cursor 连不上 | 后端是否已起；`url` 主机/端口是否与浏览器访问一致（IDE 不走 Vite 代理） |
| 401 / 无工具 | Token 是否过期或复制不完整；header 名是否为 `X-Project-Token` |
| 工具报无权限 / 空列表 | Token 是否属于当前要查的那个项目 |
| 只有只读工具 | Token 所属成员角色是否勾选了 `mcp:flow:write` / `mcp:api:import` 等；改权限后**必须**重连/刷新 MCP |
| 只有旧配置 | 刷新 Token 后须重新复制整段 `mcp.json` |
