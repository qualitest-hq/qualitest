# Qualitest · Product concept map

> **Purpose:** One-screen map of objects, main path, and where docs live.  
> **Not:** deploy guide, node field dictionary, or test checklists — see the index below.  
> Chinese: [project-summary.md](./project-summary.md)

---

## 1. Workspace map

| Path | Role |
| ---- | ---- |
| `qualitest/` | Platform backend (Spring Boot) + `qualitest-ui/` SPA |
| `qualitest-demo-mall/` | Optional shop API target (separate Compose; snapshots/restore via the archive-point plugin) |
| `qualitest-intellij-plugin/` | IDEA plugin: scan Java Controllers → upload (optional; other stacks use MCP `import_apis`) |
| `qualitest-all/` | Local aggregate workspace (no own Git) |

REST/JSON between UI and API; Run/debug hit the project env `baseUrl` (Demo often `http://localhost:8801`).

---

## 2. Core objects

| Object | One-liner |
| ------ | --------- |
| **Test project** | Isolation boundary: members, tokens, APIs, flows, assets, auth |
| **Environment** | SUT `baseUrl`; optional “allow destructive restore” (then serial Runs on that env) |
| **API asset** | method/path/schema/test values/auth mode; from IDEA plugin, MCP `import_apis`, Web, or template prefab |
| **Test flow** | Canvas graph (exactly 8 node types); edits via AI Staging or property panel |
| **Asset library** | Reusable values; login secrets prefer `{{asset.*}}`; files use `storagePath` → multipart |
| **Run** | One execution; details include timeline, HTTP, audit steps (`run_config` / `snapshot`) |

Run variables: `{{flow.*}}` · `{{env.*}}` · `{{asset.*}}` — [flow-variables-and-values.en.md](./flow-variables-and-values.en.md). Assert paths: [test-flow-nodes.en.md](./test-flow-nodes.en.md).

---

## 3. Main path (human-reproducible)

```text
API ingest (IDEA plugin / MCP import_apis / Web)
  → Debug console (pick env)
  → Create/open test flow
  → AI assistant design or fix
  → Staging ✓ each unit (empty nodes ≠ success)
  → Save (canvas shows nodes)
  → Run → details / AI fix or manual edit on failure
```

| Rule | Notes |
| ---- | ----- |
| **Edit graph** | Web AI → Staging → save; [ai-staging.en.md](./ai-staging.en.md); MCP **read-only by default**; enable write (build the flow) / run (hit Run); scenarios in [mcp.en.md §0](./mcp.en.md) |
| **Staging** | ✓ commits; delete ✓ is the only confirm; empty `nodes` ≠ success |
| **Auth** | On the **project**, not the environment — §4 |
| **Mutating scenarios** | Load demo scenario first; optional `snapshotBefore`; enable archive-point plugin + `allowDestructiveReset` |

---

## 4. Project auth

Configured in project settings → auth. Shared by Normalizer, Run, and debug.

### Templates & profiles

| Concept | Notes |
| ------- | ----- |
| `test_project_template` | One row = one Profile; built-ins: RuoYi Bearer/Session, client Bearer, admin Bearer |
| Apply | Copy `authProfiles[0]` (match / header / responseConvention) into project `authProfiles` (**new ids**, no API list on the Profile); seed `templateApis[]` into project APIs only (skip existing method+path); optional envs/assets/flows. Managed header: complete header in `authProfiles[0]`, else login-flow extracts, else `authProfiles[0].credential`, else reject the row |
| New project | **At least one** template; dual mall: admin Bearer then client Bearer |
| Anonymous | **Runtime SSOT = API `auth.mode=none`**; prefab `apis[]` seeds only (missing mode rejected), not a second roster |
| Empty config | No anonymous fallback when Profiles empty; illegal auth JSON rejected; Profiles with empty apis → settings banner |

### Three layers

| Layer | Notes |
| ----- | ----- |
| Project `authProfiles` | Header template (`headerName` + `headerValueTemplate`) + prefab `apis[]`; unmatched `pathPrefix` → **no managed header** |
| API `auth.mode` | **Required** `none` / `inherit` / `override` (Web / MCP / IDEA writes must include it; blank illegal). IDEA sets `none`/`inherit` from anonymous annotations |
| Node headers | Managed auth applied **at Run only** from project config; not persisted at design time; unmarked headers never silently change |

**Match:** `authProfileId` if set; else longest `pathPrefix`; unmatched → no managed header. **`pathPrefix="/"` forbidden.**

**Login extracts:** `name` is a full path such as `asset.adminAuth.token` into the asset library; Profile header uses `{{asset.adminAuth.token}}` etc. **Managed-header apply uses only API `auth.mode`** (`none` skip; `inherit`→Profile; `override`→API header)—not prefab roster / extracts skip. Missing writers are not hard-blocked at design time; real Runs fail on undefined placeholders. Uploads must include mode; optional upload protection (`syncProtected=1` skips the row; built-in prefab APIs default to `1`).

| Side | Typical path | Extract |
| ---- | ------------ | ------- |
| Client | `/api/account/auth/login` | `$.data.token` → `asset.clientAuth.token` |
| Admin | `/login` | `$.token` → `asset.adminAuth.token` |

Same side: login once (or subflow), reuse managed Bearer on `asset.*` (probe-then-login: whitelist `[200,401,403]` + Condition `http.status=200` and `http.expectedMatch`; API `expectedResponseKind` default json). Dual-side same graph: two logins, two extracts — never overwrite one credential path (`AUTH_LOGIN_FLOWKEY_COLLISION`). Missing credential writers no longer emit `AUTH_TOKEN_MISSING`; real Runs fail on undefined placeholders. Managed headers apply at Run only; never persisted on nodes at design time (no soft tip codes). AI: `list_project_auth_profiles` + `upsert_auth_profile`; next turn may carry `runRiskWarnings`. Details: [ai-staging.en.md](./ai-staging.en.md) · [faq.en.md](./faq.en.md) · [project-template.en.md](./project-template.en.md).

Credentials may come from extracts (`asset`/`flow`), scenario `inSeed`, or env vars. Prefer the asset library for reusable accounts; do not put plaintext passwords on the graph.

### Snapshot on writes

HTTP nodes may enable **snapshot before step** (`snapshotBefore`). On checkpoint failure, env plugin config `onSnapshotFailure` chooses `abort` (stop the Run) or `continue` (audit then proceed)—no strategy-level pause. Checkpoint goes through platform plugin `qualitest.sut-db-archive-point` (`sdap` on the SUT + project `bindAlias`); the plugin must be enabled and `allowDestructiveReset` on. With the gate off, checkpoint skips silently. Each checkpoint uses a new saveId. Full mounted store scope (not per-table). **Serial Runs per env when the destructive gate is on.** Upload plugin zip under sidebar **Test Management → Plugin Host** (`POST /project/pluginHost/install`, host-wide registry); install CLI on the SUT separately. Project mounts stay on the project’s plugin-mount page.

HTTP `retryUntil`: max N attempts (default 1), interval M ms, optional `until` rules for re-calling the same HTTP node until business state is ready.

---

## 5. AI & Staging (short)

Details: [ai-staging.en.md](./ai-staging.en.md) · [flow-variables-and-values.en.md](./flow-variables-and-values.en.md) · [assets.en.md](./assets.en.md) · [faq.en.md](./faq.en.md)

New chat + short prompt + real api ids for long flows. Staging must clear before save counts. Semi-auto: confirm asset/auth proposals in chat. Failure paths: “expect business reject” + literals. MCP read-only by default (can list auth Profiles); grant write (`mcp:flow:write`) / run (`mcp:run`) / **import APIs** (`mcp:api:import`) on the member role (reconnect after changing permissions). Scenarios for backend & frontend: [mcp.en.md §0](./mcp.en.md). Import works for any stack via `import_apis` — not Java-only.

---

## 6. Doc index

| Doc | When |
| --- | ---- |
| **This file** | Concepts, auth, main path |
| [test-flow-nodes.en.md](./test-flow-nodes.en.md) | Seven node types + assert dialects |
| [ai-staging.en.md](./ai-staging.en.md) | AI Diff / Staging |
| [flow-variables-and-values.en.md](./flow-variables-and-values.en.md) | `{{…}}` & HTTP test values |
| [assets.en.md](./assets.en.md) | Asset library / fixture files |
| [faq.en.md](./faq.en.md) | Day-to-day Q&A (not smoke-test quirks) |
| [mcp.en.md](./mcp.en.md) | MCP tools; §0 plain-language write/run scenarios (backend & frontend) |
| [deploy.en.md](./deploy.en.md) | Deploy / Compose |
| [Demo AI prompts](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md) | Target-app flow prompts |
| Chinese handbook | [全面测试手册.md](./全面测试手册.md) |
