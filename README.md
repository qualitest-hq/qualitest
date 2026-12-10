<div align="center">

# 质衡 · Qualitest

<img src="./docs/images/logo.png" alt="质衡 Qualitest" width="96" />

**在 Cursor 里：导入接口 → 写测试流 → 跑流 → 挂了继续改**

开源接口自动化测试平台 · 画布编排 · AI Diff · IDEA / MCP 入库

<br/>

[![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=for-the-badge)](LICENSE)
[![Website](https://img.shields.io/badge/Website-qualitest-0ea5e9?style=for-the-badge)](https://qualitest-hq.github.io/qualitest/)
[![GHCR](https://img.shields.io/badge/GHCR-app%20%7C%20web-24292f?style=for-the-badge&logo=github)](https://github.com/orgs/qualitest-hq/packages?repo_name=qualitest)
[![Gitee](https://img.shields.io/badge/Gitee-镜像-c71d23?style=for-the-badge)](https://gitee.com/qualitest-hq/qualitest)
[![QQ](https://img.shields.io/badge/QQ%20群-1105468427-12b7f5?style=for-the-badge)](https://qm.qq.com/q/FBa9jDRhm)

<br/>

[官网](https://qualitest-hq.github.io/qualitest/) ·
[在线演示](#在线演示) ·
[English](./README.en.md) ·
[MCP 说明](./docs/mcp.md) ·
[试一把](#-试一把) ·
[功能演示](#-功能演示) ·
[演示视频](https://www.bilibili.com/video/BV1hSHW6kERG/) ·
[QQ 交流群](https://qm.qq.com/q/FBa9jDRhm)

<br/>

<p align="center">
  <img src="./docs/images/canvas-glance.gif" alt="测试流画布：多步接口编排与运行" width="720" />
</p>

<p><strong>主叙事</strong>：改完代码不必先切 Postman —— 用 MCP 在 Cursor 里造流、跑流；也可用 Web 画布与调试台完整自测。</p>

<details>
<summary><strong>English Summary</strong> — value prop &amp; quick start · <a href="./README.en.md">full English README</a></summary>

<br/>

**Qualitest**: in Cursor — **import APIs → write a test flow → run it → fix failures in chat**. Also a full Web console + canvas. Ingest via IntelliJ **or** MCP (not Java-only).

```bash
git clone https://github.com/qualitest-hq/qualitest.git && cd qualitest
chmod +x scripts/quick-start.sh && ./scripts/quick-start.sh
```

Windows: `git clone https://github.com/qualitest-hq/qualitest.git` then `cd qualitest` and `scripts\quick-start.bat`.

**Try it now:** [https://qualitesthq.cn/](https://qualitesthq.cn/) · **`demo`** / **`demo123`**. Target app: [https://demo.qualitesthq.cn/](https://demo.qualitesthq.cn/). Local install: `http://localhost:5180` · **`admin`** / **`admin123`**. Docs: [README.en.md](./README.en.md) · [mcp.en.md](./docs/mcp.en.md).

</details>

</div>

<br/>

## 在线演示

不用克隆，不用 Docker。浏览器打开就能登录。

| 打开 | 地址 | 这是什么 |
|------|------|----------|
| **质衡** | [https://qualitesthq.cn/](https://qualitesthq.cn/) | 产品本身。进去看调试台、测试流画布，以及已经配好的演示项目 |
| **靶场** | [https://demo.qualitesthq.cn/](https://demo.qualitesthq.cn/) | 被测系统。演示里的测试流，请求打的就是这个站 |

两个站同一个账号：

| 账号 | 密码 |
|------|------|
| `demo` | `demo123` |

先开质衡，用这个账号登录，打开项目「质衡演示靶场」。想在自己机器上跑，再看下面的本地安装。

### 5 分钟起栈

**Linux / macOS / Git Bash**（整段复制）：

```bash
git clone https://github.com/qualitest-hq/qualitest.git
cd qualitest
chmod +x scripts/quick-start.sh
./scripts/quick-start.sh
```

**Windows**（PowerShell 或命令提示符，整段复制）：

```bat
git clone https://github.com/qualitest-hq/qualitest.git
cd qualitest
scripts\quick-start.bat
```

浏览器打开 `http://localhost:5180`，登录 **`admin`** / **`admin123`**（仅本机）。这是 Docker 一键。不用 Docker（本机 MySQL / Redis、建库、导 SQL）见 [部署说明 · 甲](./docs/deploy.md#甲不用-docker)。验收、端口占用、靶场联调见 [部署说明 · 乙](./docs/deploy.md#乙docker-一键)。不想装，直接用上面的 [在线演示](#在线演示)。

<p align="center"><strong>主链路</strong>：接口入库 → 调试台 → 测试流画布 → AI Diff → MCP</p>

---

## 😩 为什么需要质衡

测接口这件事，团队里往往碎成一地：

| 以前 | 现在（质衡） |
|:-----|:-------------|
| 接口路径手抄进 Postman，各维护一份集合 | **IDEA 插件**或 **MCP 导入**入库，团队共用同一份清单（不限 Java） |
| 测试 / 预发 / 生产环境切换靠改 URL | 项目内调试台，一键切环境再发请求 |
| 多步用例靠长脚本，改一处查半天 | 画布拖拽编排，断点与断言一眼可见 |
| AI 改流程心里没底，怕悄悄写乱 | 自然语言出建议，**先看 Diff 再合并** |
| 改完代码还要切 Postman / 浏览器自测 | **MCP 写流 / 跑流**：Cursor 里搭流并跑通（前后端都适用） |

一句话：你专注「测什么」，平台负责少折腾。

---

## 🔗 一条链路走完

> **从哪来 → 怎么调 → 怎么串 → 谁帮设计**，连成闭环。

| ① | ② | ③ | ④ | ⑤ |
|:---:|:---:|:---:|:---:|:---:|
| **接口入库** | **调试台** | **测试流编排** | **AI 辅助** | **MCP 接入** |
| 插件 / MCP 导入 | 多环境自测 | 画布拖拽串联 | Diff 再合并 | 写流=搭编排 · 跑流=点运行 |

<p align="center"><sub>闭环 · 少切换 · 少重复录入</sub></p>

| 仓库 | 角色 | GitHub | Gitee（只读镜像） |
|:-----|:-----|:-------|:------------------|
| **本仓** | 质衡平台 + Web（`qualitest-ui/`） | [qualitest](https://github.com/qualitest-hq/qualitest) | [qualitest](https://gitee.com/qualitest-hq/qualitest) |
| qualitest-demo-mall | 可选靶场，零配置体验演示场景 | [qualitest-demo-mall](https://github.com/qualitest-hq/qualitest-demo-mall) | [qualitest-demo-mall](https://gitee.com/qualitest-hq/qualitest-demo-mall) |
| qualitest-intellij-plugin | IDEA 插件：Java Controller → 平台（可选；其它栈可用 MCP `import_apis`） | [qualitest-intellij-plugin](https://github.com/qualitest-hq/qualitest-intellij-plugin) | [qualitest-intellij-plugin](https://gitee.com/qualitest-hq/qualitest-intellij-plugin) |

> **托管**：GitHub 为主仓（Issue / PR / Release / CI）；Gitee 为国内只读镜像，请勿向镜像提交代码。

---

## 👥 谁适合用

<table>
<tr>
<td width="50%" valign="top">

### 写接口的人

**不用手抄第二遍，顺手就能自测**

**Java**：装 IntelliJ 插件，Controller 一键同步。**其它语言 / 栈**：在 Cursor 等编辑器接 MCP，给成员角色勾选 `mcp:api:import` 后用 `import_apis` 入库。团队共享同一份清单；调试台立刻自测，再也不用问「这个路径到底是多少」。

</td>
<td width="50%" valign="top">

### 测接口的人

**调试台就长在项目里**

选中接口即可发请求，一键切换测试 / 预发 / 生产。参数、请求体、响应当场看清；单接口验证在这里完成，多步串联交给测试流。

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 编排用例的人

**画布拖拽，比写脚本直观**

用流程图画出先后依赖、分支与多接口串联。登录、OAuth 等常见步骤可收成子流复用；哪里断了、哪里要加断言，一眼看清。

→ 节点说明见 [`docs/test-flow-nodes.md`](./docs/test-flow-nodes.md)

</td>
<td width="50%" valign="top">

### 想省时间的人

**AI 当助手，你来拍板**

用自然语言描述意图——AI 结合**本项目真实接口**给出修改建议。**先预览 Diff，确认后再合并**，不会悄悄改乱你的流程。

→ 靶场提示集：[AI 测试流提示](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md)

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 用 AI 编辑器写代码的人

**改完代码，在 Cursor 里搭流并跑通**

通过标准 MCP 接入。**写流** = 让 Agent 帮你搭 / 改测试流；**跑流** = 让 Agent 帮你点运行，挂了把失败步骤拉回对话。  
**后端**：改完接口少开 Postman。**前端**：先按页面路径把接口链路跑通，再分清是页面锅还是服务端锅。默认只能看；写库 / 跑库要在项目设置里打开。

→ 场景说明见 [`docs/mcp.md`](./docs/mcp.md)

</td>
<td width="50%" valign="top">

### 带团队的人

**协作按项目隔离**

按项目邀请成员、分配角色；为插件与 CI 单独签发 Token，工具接入不共用个人密码，边界清晰。

</td>
</tr>
</table>

---

## 🎬 功能演示

完整演示视频（约 3 分半，B 站）：[质衡 Qualitest｜在 Cursor 里把接口测通](https://www.bilibili.com/video/BV1hSHW6kERG/)

建议以 [qualitest-demo-mall](https://github.com/qualitest-hq/qualitest-demo-mall) 为被测；Java 同步可选 [qualitest-intellij-plugin](https://github.com/qualitest-hq/qualitest-intellij-plugin)。

### 接口调试台

选中接口 → 切换测试 / 预发 / 生产环境 → 发请求 → 看响应与耗时。

<p align="center">
  <img src="./docs/images/debug-200.gif" alt="接口调试台：发请求得到 200" width="960" />
</p>

### 测试流画布

从节点面板拖出 HTTP / 断言 / 条件 / 子流 → 连线 → 运行；时间线可展开每步结果。节点说明见 [`docs/test-flow-nodes.md`](./docs/test-flow-nodes.md)。

<p align="center">
  <img src="./docs/images/canvas-glance.gif" alt="测试流画布一览" width="960" />
</p>

### AI 辅助设计

在测试流旁打开 AI 面板，用自然语言描述意图（如「登录失败再重试」）→ **先预览 Diff，确认后再合并**。靶场提示集：[AI 测试流提示](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md)（需管理员配置大模型；无 Key 可跳过）。

<p align="center">
  <img src="./docs/images/ai-diff.gif" alt="AI 辅助改流：停在 Diff、确认后再合并" width="960" />
</p>

### MCP 接入

默认只能看；写流 / 跑流 / 导接口由成员角色权限（`mcp:flow:write` / `mcp:run` / `mcp:api:import`）决定。人话说明见 [`docs/mcp.md`](./docs/mcp.md)。

<p align="center">
  <img src="./docs/images/mcp-write.gif" alt="MCP 写流：Cursor 搭流后 Web 画布 SSE 同步" width="960" />
</p>

<p align="center">
  <img src="./docs/images/mcp-run.gif" alt="MCP 跑流：Cursor 调 run_test_flow，失败拉回对话" width="960" />
</p>

| 开关 | 人话 | 谁更吃这套 |
|:-----|:-----|:-----------|
| **自动写流** | 让 Cursor 帮你搭 / 改测试流 | 后端改完接口造链路；前端按页面路径先验接口 |
| **自动跑流** | 让 Cursor 帮你点运行，挂了拉回对话再修 | 两边都少切浏览器 |

1. 项目设置复制 `mcp.json` → Cursor 出现 qualitest 工具  
2. （推荐）开写流 + 跑流并**重连 MCP**  
3. `create_flow` / `submit_*` 造流 → `run_test_flow` 跑通；Web 画布经 SSE 同步  
4. 只读时仍可用 `list_flows` / `get_graph_summary` / `get_run_failure` 勘察  

### IDEA 插件（可选）

IDE 插件市场搜 **Qualitest Helper**（[Marketplace](https://plugins.jetbrains.com/plugin/34434-qualitest-helper)）。Tools → Qualitest Helper：**项目级上传** / Controller **全部上传** / **选择上传**。详细步骤见 [插件仓](https://github.com/qualitest-hq/qualitest-intellij-plugin#使用方式)。

### 推荐试用路径

1. **主链路**：插件或 MCP 入库 → 调试台发通 → 建项勾鉴权模板 → 画布挂登录子流 → 串业务 HTTP / 断言 → Run；失败可用 AI 修复后再绿。  
2. **MCP 造流**：接 Token → 开写流 / 跑流并重连 → Cursor 造流并 Run → 回 Web 看画布（失败则 `get_run_failure` 再修）。  
3. **写库可回滚**（库存档点插件）：加载失败场景 → 环境开「允许还原」并启用 `qualitest.sut-db-archive-point` → HTTP 勾「执行前快照」→ 失败暂停后选「还原并重试」；时间线可见 snapshot / restore。

---

## ⚡ 试一把

需 Docker + Compose V2。**脚本结束不等于能立刻登录**，请等后端健康 / Flyway 跑完（可 `docker compose logs -f app`）。

按系统只复制一段。不用 Docker 见 [部署说明 · 甲](./docs/deploy.md#甲不用-docker)；Docker 一键、端口冲突和靶场 `baseUrl` 见 [部署说明 · 乙](./docs/deploy.md#乙docker-一键)。上面 [5 分钟起栈](#5-分钟起栈) 是 Docker 那一条。

浏览器打开 `http://localhost:5180`。登录 **`admin`** / **`admin123`**（仅本机，勿用于公网）。不想装：看 [在线演示](#在线演示)。

### 官方镜像

Compose 默认阿里云（匿名 pull）：

| 镜像 |
|------|
| `registry.cn-hangzhou.aliyuncs.com/qualitest-hq/qualitest-app` |
| `registry.cn-hangzhou.aliyuncs.com/qualitest-hq/qualitest-web` |

GHCR 备份：[qualitest-app](https://github.com/qualitest-hq/qualitest/pkgs/container/qualitest-app) · [qualitest-web](https://github.com/qualitest-hq/qualitest/pkgs/container/qualitest-web)。改回 GHCR：`.env` 设 `QUALITEST_IMAGE_PREFIX=ghcr.io/qualitest-hq`。部署细节见 [deploy.md](./docs/deploy.md)

想完整体验（靶场 + 接口入库 + AI / MCP）：见 [部署说明](./docs/deploy.md) · [qualitest-demo-mall](https://github.com/qualitest-hq/qualitest-demo-mall) · [MCP](./docs/mcp.md) · [IDEA 插件](https://github.com/qualitest-hq/qualitest-intellij-plugin)（Java 可选）。

<details>
<summary>更多文档</summary>

- [部署说明](./docs/deploy.md) · [产品概念](./docs/project-summary.md) · [FAQ](./docs/faq.md)
- [测试流节点](./docs/test-flow-nodes.md) · [MCP](./docs/mcp.md) · [项目模板](./docs/project-template.md)
- [路线图](./ROADMAP.md) · [前端 / 桌面](./qualitest-ui/README.md) · [贡献指南](./CONTRIBUTING.md) · [行为准则](./CODE_OF_CONDUCT.md) · [安全策略](./SECURITY.md)
- [English README](./README.en.md)

</details>

---

<div align="center">

**质衡 Qualitest** · 让质量保障更高效 · [Apache-2.0](LICENSE)（可商用） · [贡献指南](CONTRIBUTING.md) · [行为准则](CODE_OF_CONDUCT.md) · [安全策略](SECURITY.md) · [QQ 交流群](https://qm.qq.com/q/FBa9jDRhm)（`1105468427`）

<sub>部署细节以 [`docs/deploy.md`](./docs/deploy.md) 为准。名称与标识「质衡」「Qualitest」归项目维护方；贡献许可见 [CONTRIBUTING](CONTRIBUTING.md)。</sub>

</div>
