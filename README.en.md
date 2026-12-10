<div align="center">

# Qualitest · 质衡

<img src="./docs/images/logo.png" alt="Qualitest" width="96" />

**In Cursor: import APIs → write a test flow → run it → fix failures in chat**

Open-source API automation · flow canvas · AI Diff · IntelliJ / MCP ingest

<br/>

[![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=for-the-badge)](LICENSE)
[![Website](https://img.shields.io/badge/Website-qualitest-0ea5e9?style=for-the-badge)](https://qualitest-hq.github.io/qualitest/)
[![GHCR](https://img.shields.io/badge/GHCR-app%20%7C%20web-24292f?style=for-the-badge&logo=github)](https://github.com/orgs/qualitest-hq/packages?repo_name=qualitest)
[![Gitee](https://img.shields.io/badge/Gitee-mirror-c71d23?style=for-the-badge)](https://gitee.com/qualitest-hq/qualitest)
[![QQ](https://img.shields.io/badge/QQ%20group-1105468427-12b7f5?style=for-the-badge)](https://qm.qq.com/q/FBa9jDRhm)

<br/>

[Website](https://qualitest-hq.github.io/qualitest/) ·
[Live demo](#live-demo) ·
[中文 README](./README.md) ·
[MCP](./docs/mcp.en.md) ·
[Try it](#try-it) ·
[Demos](#demos) ·
[Video](https://www.bilibili.com/video/BV1hSHW6kERG/) ·
[QQ group](https://qm.qq.com/q/FBa9jDRhm)

<br/>

<p align="center">
  <img src="./docs/images/canvas-glance.gif" alt="Test-flow canvas: orchestrate and run multi-step API flows" width="720" />
</p>

<p><strong>Pitch</strong>: after changing code, stay in Cursor — MCP builds and runs the flow. Or use the full Web debugger + canvas.</p>

</div>

<br/>

## Live demo

No clone, no Docker. Open a browser and sign in.

| Open | URL | What it is |
|------|------|------------|
| **Qualitest** | [https://qualitesthq.cn/](https://qualitesthq.cn/) | The product: debugger, flow canvas, and a project already set up |
| **Target app** | [https://demo.qualitesthq.cn/](https://demo.qualitesthq.cn/) | The system under test. Demo flows call this site |

Same account on both sites:

| Username | Password |
|----------|----------|
| `demo` | `demo123` |

Start with Qualitest and open the project **质衡演示靶场**. To run it on your own machine, use the local install below.

### 5-minute Quick Start

**Linux / macOS / Git Bash** (paste the whole block):

```bash
git clone https://github.com/qualitest-hq/qualitest.git
cd qualitest
chmod +x scripts/quick-start.sh
./scripts/quick-start.sh
```

**Windows** (PowerShell or Command Prompt, paste the whole block):

```bat
git clone https://github.com/qualitest-hq/qualitest.git
cd qualitest
scripts\quick-start.bat
```

Open `http://localhost:5180`. Sign in **`admin`** / **`admin123`** (local only). This block is the Docker one-click path. No Docker (local MySQL / Redis, create the database, import SQL): [deploy.en.md · A](./docs/deploy.en.md#a-no-docker). Port conflicts and the demo target: [deploy.en.md · B](./docs/deploy.en.md#b-docker-one-click). To skip install, use the [live demo](#live-demo) above.

<p align="center"><strong>Loop</strong>: API ingest → console → flow canvas → AI Diff → MCP</p>

---

## Why Qualitest

API testing often fragments across tools and people:

| Before | With Qualitest |
|:-------|:---------------|
| Hand-copy paths into Postman; everyone keeps their own collection | **IntelliJ plugin** or **MCP import** into one shared inventory (not Java-only) |
| Env switches mean editing URLs by hand | In-project console: pick test / staging / prod, then send |
| Multi-step cases live in long scripts | Canvas orchestration — breaks and asserts stay visible |
| AI edits feel unsafe | Natural-language suggestions; **Diff before merge** |
| After changing code, self-test still means Postman / the browser | **MCP write / run**: build and run the flow in Cursor (backend and frontend) |


You focus on **what** to test; the platform cuts the busywork.

---

## One loop

> **Where APIs come from → how you call them → how you chain them → who helps you design.**

| ① | ② | ③ | ④ | ⑤ |
|:---:|:---:|:---:|:---:|:---:|
| **API ingest** | **Console** | **Test flows** | **AI assist** | **MCP** |
| Plugin / MCP import | Multi-env debug | Canvas orchestration | Diff then merge | Write=build · run=hit Run |

<p align="center"><sub>Closed loop · fewer switches · less re-entry</sub></p>

| Repo | Role | GitHub | Gitee (read-only mirror) |
|:-----|:-----|:-------|:-------------------------|
| **This repo** | Platform + Web (`qualitest-ui/`) | [qualitest](https://github.com/qualitest-hq/qualitest) | [qualitest](https://gitee.com/qualitest-hq/qualitest) |
| qualitest-demo-mall | Optional shop API target for demos | [qualitest-demo-mall](https://github.com/qualitest-hq/qualitest-demo-mall) | [qualitest-demo-mall](https://gitee.com/qualitest-hq/qualitest-demo-mall) |
| qualitest-intellij-plugin | IDEA plugin: Java Controllers → platform (optional; other stacks use MCP `import_apis`) | [qualitest-intellij-plugin](https://github.com/qualitest-hq/qualitest-intellij-plugin) | [qualitest-intellij-plugin](https://gitee.com/qualitest-hq/qualitest-intellij-plugin) |

> **Hosting**: GitHub is canonical (Issues / PRs / Releases / CI). Gitee is a China-friendly read-only mirror — do not push to the mirror.

---

## Who it's for

<table>
<tr>
<td width="50%" valign="top">

### API authors

**No second copy-paste — and you can self-test**

**Java**: install the IntelliJ plugin and sync Controllers in one click. **Other stacks**: connect MCP in Cursor (etc.), grant the member role `mcp:api:import`, then `import_apis` into the project library. Teams share one inventory; self-test in the console — no private Postman collections, no “what’s the real path?” chats.

</td>
<td width="50%" valign="top">

### API testers

**Debug console lives in the project**

Select an API and send; switch test / staging / prod in one click. Params, body, and response are right there. Single-call checks stay here; multi-step chains belong to test flows.

</td>
</tr>
<tr>
<td width="50%" valign="top">

### Case designers

**Drag-and-drop beats long scripts**

Build order, branches, and multi-API chains on a canvas. Fold login / OAuth into reusable subflows. Where it breaks and what to assert stays visible.

→ Node reference: [`docs/test-flow-nodes.en.md`](./docs/test-flow-nodes.en.md)

</td>
<td width="50%" valign="top">

### People who want speed

**AI suggests; you decide**

Describe intent in natural language — suggestions use **this project’s real APIs**. **Preview the Diff, then merge** — nothing silently rewrites your canvas.

→ Demo prompts: [AI test-flow prompts](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md)

</td>
</tr>
<tr>
<td width="50%" valign="top">

### AI-assisted coding

**After you change code, build and run the flow in Cursor**

Connect via standard MCP. **Auto-write** = the agent builds / edits the test flow; **auto-run** = the agent hits Run and pulls failures back into the chat.  
**Backend**: fewer Postman hops after shipping an API. **Frontend**: verify the API path your page depends on before blaming the UI. Read-only by default; enable write / run in project settings.

→ Plain-language scenarios: [`docs/mcp.en.md`](./docs/mcp.en.md)

</td>
<td width="50%" valign="top">

### Team leads

**Collaboration is project-scoped**

Invite members and assign roles per project. Issue separate Tokens for the plugin and CI — no shared personal passwords.

</td>
</tr>
</table>

---

## Demos

Full walkthrough video (~3.5 min, Bilibili, Chinese): [Qualitest — test APIs end-to-end in Cursor](https://www.bilibili.com/video/BV1hSHW6kERG/)

Prefer [qualitest-demo-mall](https://github.com/qualitest-hq/qualitest-demo-mall) as the SUT; Java sync is optional via [qualitest-intellij-plugin](https://github.com/qualitest-hq/qualitest-intellij-plugin).

### API console

Select an API → switch test / staging / prod → send → inspect response and latency.

<p align="center">
  <img src="./docs/images/debug-200.gif" alt="API console: send request, get 200" width="960" />
</p>

### Test-flow canvas

Drag HTTP / assert / condition / subflow nodes → wire edges → run; expand the timeline per step. Node reference: [`docs/test-flow-nodes.en.md`](./docs/test-flow-nodes.en.md).

<p align="center">
  <img src="./docs/images/canvas-glance.gif" alt="Test-flow canvas at a glance" width="960" />
</p>

### AI design

Open the AI panel beside a flow, describe intent (e.g. “retry after login failure”) → **preview Diff, then merge**. Demo prompts: [AI test-flow prompts](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md) (needs an admin-configured model; skip if you have no key).

<p align="center">
  <img src="./docs/images/ai-diff.gif" alt="AI flow edit: stop at Diff, merge only after confirm" width="960" />
</p>

### MCP

Read-only by default; write / run / import are gated by member-role permissions (`mcp:flow:write` / `mcp:run` / `mcp:api:import`). Plain-language write-up: [`docs/mcp.en.md`](./docs/mcp.en.md).

<p align="center">
  <img src="./docs/images/mcp-write.gif" alt="MCP write: Cursor builds the flow; Web canvas syncs over SSE" width="960" />
</p>

<p align="center">
  <img src="./docs/images/mcp-run.gif" alt="MCP run: Cursor calls run_test_flow; failures return to chat" width="960" />
</p>

| Switch | In plain terms | Who benefits |
|:-------|:---------------|:-------------|
| **Auto-write** | Cursor builds / edits the test flow | Backend authors the chain after an API change; frontend mirrors the page path first |
| **Auto-run** | Cursor hits Run; failures return to the chat | Both sides hop to the browser less |

1. Copy `mcp.json` from project settings → qualitest tools appear in Cursor  
2. (Recommended) enable write + run and **reconnect MCP**  
3. `create_flow` / `submit_*` to build → `run_test_flow` to verify; Web canvas syncs over SSE  
4. Read-only still supports `list_flows` / `get_graph_summary` / `get_run_failure`  

### IDEA plugin (optional)

Install **Qualitest Helper** from the IDE marketplace ([Marketplace](https://plugins.jetbrains.com/plugin/34434-qualitest-helper)). Tools → Qualitest Helper: **project-level upload** / Controller **upload all** / **select upload**. Details: [plugin repo](https://github.com/qualitest-hq/qualitest-intellij-plugin#使用方式).

### Suggested trial paths

1. **Main loop**: ingest via plugin or MCP → console OK → new project with auth templates → hang a login subflow → business HTTP / asserts → Run; on failure, AI fix then green.  
2. **MCP create**: connect Token → enable write / run and reconnect → create and run from Cursor → check the Web canvas (on failure, `get_run_failure` then fix).  
3. **Writable SUT rollback** (archive-point plugin): load a fail scenario → env allow restore and enable `qualitest.sut-db-archive-point` → HTTP snapshot-before → on pause choose restore & retry; timeline shows snapshot / restore.

---

## Try it

Requires Docker + Compose V2. **Containers up ≠ ready to log in** — wait until the backend is healthy / Flyway finishes (`docker compose logs -f app`).

Paste only the block for your OS. The blocks in [5-minute Quick Start](#5-minute-quick-start) are the Docker path. No Docker is [deploy.en.md · A](./docs/deploy.en.md#a-no-docker). Port conflicts and the demo `baseUrl` are in [deploy.en.md · B](./docs/deploy.en.md#b-docker-one-click).

Open `http://localhost:5180`. Sign in **`admin`** / **`admin123`** (local only — do not expose on the public internet). To skip install, use the [live demo](#live-demo).

### Official images

Compose defaults to Aliyun (anonymous pull):

| Image |
|------|
| `registry.cn-hangzhou.aliyuncs.com/qualitest-hq/qualitest-app` |
| `registry.cn-hangzhou.aliyuncs.com/qualitest-hq/qualitest-web` |

GHCR copies: [qualitest-app](https://github.com/qualitest-hq/qualitest/pkgs/container/qualitest-app) · [qualitest-web](https://github.com/qualitest-hq/qualitest/pkgs/container/qualitest-web). Switch back: `QUALITEST_IMAGE_PREFIX=ghcr.io/qualitest-hq` in `.env`. Details: [deploy.en.md](./docs/deploy.en.md)

Full loop (demo target + API ingest + AI / MCP): see [Deploy](./docs/deploy.en.md) · [qualitest-demo-mall](https://github.com/qualitest-hq/qualitest-demo-mall) · [MCP](./docs/mcp.en.md) · [IDEA plugin](https://github.com/qualitest-hq/qualitest-intellij-plugin) (optional for Java).

<details>
<summary>More docs</summary>

- [Deploy](./docs/deploy.en.md) · [Concepts](./docs/project-summary.en.md) · [FAQ](./docs/faq.en.md)
- [Flow nodes](./docs/test-flow-nodes.en.md) · [MCP](./docs/mcp.en.md) · [Project templates](./docs/project-template.en.md)
- [Roadmap](./ROADMAP.md) · [UI / desktop](./qualitest-ui/README.md) · [Contributing](./CONTRIBUTING.md) · [Code of Conduct](./CODE_OF_CONDUCT.md) · [Security](./SECURITY.md)
- [中文 README](./README.md)

</details>

---

<div align="center">

**Qualitest** · [Apache-2.0](LICENSE) (commercial use allowed) · [Contributing](CONTRIBUTING.md) · [Code of Conduct](CODE_OF_CONDUCT.md) · [Security](SECURITY.md) · [QQ group](https://qm.qq.com/q/FBa9jDRhm) (`1105468427`)

<sub>Deployment: [`docs/deploy.en.md`](./docs/deploy.en.md). The names “质衡” and “Qualitest” belong to the maintainers; contribution terms: [CONTRIBUTING](CONTRIBUTING.md).</sub>

</div>
