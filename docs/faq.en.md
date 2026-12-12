# Qualitest FAQ

> **For:** day-to-day debugging, flow design, and Runs.  
> **Not here:** demo scenario checklists, smoke-test quirks, Agent click paths — see [全面测试手册.md](./全面测试手册.md) §F / §G.  
> Chinese: [faq.md](./faq.md)

---

## Auth & tokens

### Run: credential placeholder undefined (`{{asset.*}}` / `{{flow.*}}` / `{{env.*}}`)

Common causes:

1. Wrong login **extract path**, or it does not match the Profile managed-header target.
2. Graph uses Bearer but has **no** matching source (extract / inSeed / env / persisted asset).
3. Login API should be anonymous (`mode=none`) but still got a managed Bearer — check API `auth.mode` (required on Web/MCP/IDEA; IDEA derives from anonymous annotations).

→ [project-summary.en.md §4](./project-summary.en.md) · [flow-variables-and-values.en.md](./flow-variables-and-values.en.md)

### Staging / save: `AUTH_*` codes

`AUTH_LOGIN_FLOWKEY_COLLISION` / login-extract / HTTP-required hard-block on **Run** only — Staging ✓ and Save can succeed while Run still fails with AUTH. Missing credential writers no longer emit `AUTH_TOKEN_MISSING`; real Runs fail on undefined placeholders instead. Check Profile `headerValueTemplate` (wrong side e.g. client using `adminAuth`) and login extracts first; not a confirm/save bug.

**AI self-heal** (same fields as project settings):

1. Before fixing login / missing credentials, call `list_project_auth_profiles`.
2. Wrong-side Profile → `upsert_auth_profile` (semi-auto: confirm card writes `auth_profiles`; full-auto: writes in-tool). Pending auth proposals block `run_test_flow` / implicit persist.
3. Next design turn filters auth/required issues from canvas graph errors into `runRiskWarnings`.
4. Login extract `name` must be a full path, e.g. `asset.adminAuth.token`.

| Code | Meaning | Fix |
| ---- | ------- | --- |
| `AUTH_LOGIN_FLOWKEY_COLLISION` | Two logins write the same credential path | Use `adminAuth` / `clientAuth` separately |
| Undefined placeholder (real Run) | Managed header refs `{{asset.*}}` etc. with no writer | Add login extract / inSeed / env; wrong-side Profile → fix project auth |

Managed headers apply at Run only from project config; design-time does not persist them; headers written explicitly in node `requestValue.headers` take precedence. Missing `requestValue.auth` or missing `mode` is illegal. No separate tip codes.

→ [ai-staging.en.md §5](./ai-staging.en.md)

### Client HTTP fails with missing `adminAuth.token`

Usually the **client Profile’s managed header points at the wrong asset** (`{{asset.adminAuth.token}}`), not a missing login node.

**How it happened:** Apply with empty flows and an incomplete header in `authProfiles[0]` reads `authProfiles[0].credential` to derive managed headers, or **rejects** the row if it cannot derive a full header.

**Fix (existing projects are not auto-migrated):**

1. Project settings → auth: edit the Profile header, or delete the same-named Profile and “Add from project template”.
2. AI: `upsert_auth_profile` on `headerValueTemplate` (semi-auto confirm).
3. New projects with a correct template Apply once correctly.

→ [project-template.en.md](./project-template.en.md) · [project-summary.en.md §4](./project-summary.en.md)

### Where to put passwords

Reusable main accounts: asset library + `{{asset.*}}`. Failure scenarios: **literals** on the node. Do not put plaintext passwords on the graph or in inSeed.

→ [assets.en.md](./assets.en.md) · [flow-variables-and-values.en.md](./flow-variables-and-values.en.md)

---

## AI & Staging

### Assistant says the graph changed; canvas is empty

✓ all Staging, then Save. “No Staging this turn” = no `submit` — ask it to submit or start a new chat with short prompt + api ids. [ai-staging.en.md](./ai-staging.en.md).

### Messy graph / two start nodes after many fixes

✕ all Staging or create a new flow. Do not patch Pinia or `graph_json` in SQL. Same under Full-auto: after >2 messy fix rounds, switch to Semi-auto and recreate.

### Full-auto stopped / nothing persisted or ran

- Default is **Semi-auto**: Staging / asset / auth Profile proposals need human confirm; canvas still needs **manual Save**; no `run_test_flow` until Full-auto.
- Full-auto: asset and auth Profile upserts write immediately; graph persists before `run_test_flow`.
- Pending asset or auth proposals block `run_test_flow` / implicit persist.
- Run readiness / AUTH hard blocks / paused await-input also stop — read the assistant bubble and tool hints.

→ [ai-staging.en.md](./ai-staging.en.md)

---

## Assets & files

### File upload Run fails or sends path as plain text

Library file upload → form-data row **`type=file`** → `{{asset.<key>.storagePath}}`. [assets.en.md](./assets.en.md).

---

## MCP

### What do auto-write and auto-run actually buy you?

| Switch | In plain terms | Who benefits |
|:-------|:---------------|:-------------|
| **Auto-write** | Cursor builds / edits the test flow — no hand-dragging | **Backend**: author the chain after shipping an API. **Frontend**: mirror the page path (login → list → submit) and verify APIs before blaming the UI |
| **Auto-run** | Cursor hits Run; failures come back into the chat | Both sides hop to the browser less; frontend can tell page bugs from server-chain bugs sooner |

Read-only by default. Grant write / run on the member role (`mcp:*`). Longer scenarios: [mcp.en.md §0](./mcp.en.md).

### MCP cannot edit the canvas

**Read-only by default** (list flows, inspect failed runs, etc.). After the Token owner’s member role has `mcp:flow:write`, MCP can call `submit_*` / `create_flow` and similar write tools; `mcp:run` gates `run_test_flow`; `mcp:api:import` gates `import_apis` only (independent of write).

**After changing role permissions you must reconnect or refresh MCP** — editors often keep the old tool list (the server does not push tool-list changes). Without write permission, edit on Web AI → Staging → Save.

→ [mcp.en.md](./mcp.en.md) · [ai-staging.md](./ai-staging.md)

---

## Deploy & project setup

### Run: `TF_STEP_ERROR: ConnectException`

HTTP step cannot reach the SUT. Often project `baseUrl` is still the placeholder `http://127.0.0.1` (port 80) — use demo `http://localhost:8801`. Ensure demo API is up.

→ [project-summary.en.md](./project-summary.en.md)

### Cannot connect / MCP 401

Backend up; correct `url` and `X-Project-Token`. [deploy.en.md](./deploy.en.md), [mcp.en.md](./mcp.en.md).

### Why must new projects pick an auth template?

Templates seed Profiles, anonymous login APIs, prefab envs/params/flows. Managed headers come from `authProfiles[0]`, login-flow extracts or `authProfiles[0].credential` (no weak dual `adminAuth` default). **Business APIs** come from the IDEA plugin, MCP `import_apis` (member role has `mcp:api:import`), or the Web API library — **not Java-only**. Dual mall: pick admin Bearer + client Bearer.

→ [project-template.en.md](./project-template.en.md) · [project-summary.en.md §4.1](./project-summary.en.md) · [mcp.en.md](./mcp.en.md)
