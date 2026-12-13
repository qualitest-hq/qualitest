# Project templates

> **Purpose:** How to apply auth / prefab asset packs into a project, AI cold-start, import / export, and save-as.  
> Chinese (canonical **JSONC shapes**): [project-template.md §1](./project-template.md)  
> Schema & samples: [project-template/](./project-template/) · AI prompt: `qualitest-system/.../project-template/AI_PROMPT.md` (same as admin **Copy prompt**).  
> Concepts & Apply details: [project-summary.en.md §5](./project-summary.en.md) · API/auth JSONC: [http-config-and-values.md](./http-config-and-values.md).

Project templates hold **auth-related APIs only** (login / probe / captcha, etc.). **Do not** stuff full business APIs into a template — ingest those via the IntelliJ plugin, MCP `import_apis`, or the Web API library ([mcp.en.md §3.5](./mcp.en.md)). Optional `templatePluginMounts` seeds **project-level plugin mounts** (`pluginId` + `mountJson`) only — never installs packages or enables env bindings.

---

## 1. What it is

One template pack may hold **multiple** Auth Profiles (`authProfiles` length ≥ 1). After you check it into a test project, Apply writes:

| Content | Result |
|---------|--------|
| `authProfiles` (≥ 1 entries) | Append each profile by **name** (skip existing names); path prefixes, managed header, response convention |
| Prefab APIs `templateApis` | Seed project API rows (skip existing method+path); each row needs `requestValue.auth.mode` (login APIs usually `none`) |
| Prefab assets `templateAssets` | Entries `{ key, value, remark }` → asset library (e.g. `adminAuth` / `clientAuth`) |
| Prefab env | Fill create-project placeholder `baseUrl`, merge env vars (customized URLs are not overwritten); **only the first env** applies when multiple exist |
| Prefab flows | Login flows, etc.; extracts can derive managed headers |
| Prefab plugin mounts `templatePluginMounts` | Upsert project mounts by `pluginId` (skip existing); **no** package install / **no** env enable |

Managed-header derivation order on Apply (per profile):

1. Full `headerName` + `headerValueTemplate` → use as-is  
2. Else **`credential`** shortcut on that profile  
3. Else derive from login HTTP `extracts` in prefab flows, matched by `credential.asset` (single-profile packs may fall back to the first extract)  
4. Still missing a full managed header → **reject that profile** (no weak default)

Empty “Add Profile” rows in project settings no longer prefill `adminAuth` Bearer — set the managed header by hand, Apply, or AI.

**Broken existing Profiles** (e.g. client bound to `adminAuth`): edit in project settings; or delete the same-named Profile then **Add from project template** and Apply; or AI `upsert_auth_profile` (semi-auto confirm). Existing project libraries are **not** rewritten automatically.

Seed samples: `RuoYi Bearer` / `RuoYi Session` / **`Mall Dual Bearer`** (editable/deletable like any custom template). Dual-side mall projects check the dual pack only.

---

## 2. Day-to-day (humans)

### 2.1 New project — pick templates

1. When creating a test project, check **at least one** template (dual mall: **Mall Dual Bearer**).  
2. After create, verify env `baseUrl` (demo target is usually `http://localhost:8801`).  
3. Prefab login flows expose both a **scenario entry** (smoke-run) and **subflow entry**; hang the subflow on the main flow and ingest business APIs via plugin / MCP / Web.

Existing projects: project settings → **Add from project template**. **Same-named Profiles are skipped entirely** (env / assets may still backfill on some paths — see §4.1 in the summary).

### 2.2 Admin CRUD

Menu **Project templates**: list, enable, clone, edit drawer. Prefab APIs / assets / envs are editable here; **prefab flows are view-only** on the canvas — you cannot add or edit graphs in the template admin. Node dialogs can write **shared API structure** back to the draft; **node test values and graph edits are not persisted**. For login flows, configure them in a test project then **Save as project template**, or import a pack that includes flows. Seed templates are editable and deletable like custom ones.

---

## 3. Import / export

Entry: project-template list → **Import** / row **Export**.

Import JSON matches DB columns (`test_project_template`): require `templateName`, `authProfiles` (≥ 1 entries), and `templateApis`; `templateAssets` / `templateEnvs` / `templateFlows` may be omitted or `[]`. Cold-start can leave `templateFlows` empty; export and save-as produce the same full-pack shape. When flows are present you can Apply directly.

Import steps:

1. Open **Import** → optional **Copy prompt**, paste into any AI to generate full-pack JSON for the target system (or multiple sides separated by `---`). The prompt asks the model to **also write `templateAssets` demo credentials** (from the target repo README, etc.) so you do not hand-fill passwords after import.  
2. Paste or upload JSON → preview / validate → confirm (optional overwrite-by-name).  
3. If you need a login flow: in a working project, check the login flow and **Save as project template** (or import a pack that already has flows); template admin stays view-only for graphs.  
4. Then Apply from the test project.

Schema: [`project-template.schema.json`](./project-template/project-template.schema.json); samples under `examples/`.

**Do not** use project templates as a full API-library ingest path; OpenAPI / plugin / MCP import of business APIs is a separate capability.

---

## 4. Save as full template from a project

Entry: test project → **Project settings** → **Save as project template**.

| Item | Rule |
|------|------|
| Primary | Checked **test flows** |
| Required | APIs and assets linked from those graphs (cannot uncheck) |
| Optional add-ons | Other APIs on the same profile, other assets, first env |
| Profile | Source profile match, managed header, and response convention → single `authProfiles` entry |
| Note | Credentials in assets are stored **in cleartext** in the template; same name may overwrite |

Acceptance sketch: project with a working login → check login flow → save as → new empty project Apply → login flow and managed headers work.

---

## 5. Boundaries vs other features

| Goal | Where |
|------|--------|
| Cold-start auth APIs / assets | Copy prompt → full-pack JSON → import |
| Prefab login flow included | Save full template from a working project (or import a pack with flows) |
| Edit login flow | Edit on the test-project canvas, then save as again (template admin cannot edit flows) |
| Business API sync | IntelliJ plugin, MCP `import_apis`, or project API library — not templates |
| Survey / write flows / import APIs | [MCP](./mcp.en.md) (**does not** write templates; import needs member permission `mcp:api:import`) |

Asset references and credential storage: [assets.en.md](./assets.en.md).