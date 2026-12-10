# Test-flow nodes

Canvas node types are defined by `FlowNodeType` (plus protocol `{name}-entry`). Custom unknown `type` values are rejected. Persisted codes are lowercase; UI labels are English.

Chinese: [test-flow-nodes.md](./test-flow-nodes.md)  
Product concepts / project auth: [project-summary.en.md](./project-summary.en.md)

---

## Overview

| type | Label | Role |
|------|-------|------|
| `http` | HTTP | Call a project-registered API |
| `http-external` | HTTP External | Call an arbitrary URL (not bound to a project API) |
| `assert` | Assert | Compare rules against context (AND) |
| `condition` | Condition | IF / ELIF / ELSE branches |
| `assign` | Assign | Write `flow` variables |
| `delay` | Delay | Wait |
| `script` | Script | GraalVM sandbox (JS / Python) |
| `subflow` | Subflow | Run another project flow as one step |
| `input` | Input | Pause for human input, write `flow`, continue |

Runs may also record audit steps (not drag-and-drop nodes): `run_config`, `snapshot` / `restore`, etc. — see Run details.

---

## HTTP project API (`http`)

Bind `testProjectApiId`; display name lives on the node shell `name` (do not persist `data.apiName`). Run uses **`data.requestValue` only** (headers / cookies / auth / query / path / body) — no fallback to the API trial column. Pre/post scripts run from **node** `preRequestScript` / `postRequestScript` (one-time copy when rebinding an API; legacy flows that relied only on API scripts need re-bind or manual copy). **`callMode` is removed** — any `data.callMode` on save/validate errors. Do not persist `data.headers` / `data.cookies` / `apiAuthMode` / `authProfileId`.

## External HTTP (`http-external`)

Separate node type: required `url` + `method`; trial values in `requestValue` (`headers` / `cookies` / `query` / `body`); scripts `preRequestScript` / `postRequestScript`. No `testProjectApiId`. External-URL permission checks; sensitive fields redacted in reports. Legacy `http` + `callMode=external` / `externalUrl` must migrate here.

Common features (`http` + `http-external`, forward + `extracts`):

- Success checks (two layers, not merged):
  - **HTTP status** `successCheck.status`: default `mode=2xx` (non-2xx fails); `whitelist` + `successValues` allows listed statuses (probe often `[200,401,403]`); `off` passes any status. Response is written to `lastResponse` so Condition can read `http.status`, `http.expectedMatch` (vs API `expectedResponseKind`: `json` / `xml` / `html` / `any`), `http.responseKind` (`json` / `xml` / `nonJson`)
  - **XML auto-parse**: when Content-Type is `text/xml`, `application/xml` or `*+xml`, or is missing / `text/plain` and the body starts with `<?xml` or `<xml>`, the body becomes an object (root element dropped; repeated elements become arrays; leaves take text incl. CDATA; attributes ignored; DOCTYPE rejected). `http.body.return_code`, asserts, conditions and extracts (`$.return_code`) then read fields directly; the raw text stays in `http.bodyText` and in the step report `response.bodyText`. On parse failure the raw string is kept and the step result is unaffected
  - **Business code** `successCheck`: optional body-code allowlist after **2xx** only; `mode=off` disables
- Placeholder resolution on params / body (`flow` / `env` / `asset`, …)
- **Project auth headers** (Profiles / managed `{{asset.*}}` / `{{flow.*}}` → [project-summary.en.md §4](./project-summary.en.md))
- Then run `extracts`; asset persistence still only on 2xx. Indefinite paths (filters / `[*]`) that hit **exactly one** value are auto-unboxed to a scalar (same as asserts) so `{{flow.x}}` works in path params; **zero** hits stay `[]`, **multiple** stay a list. Do not append `[n]` after a filter — JsonPath applies the index to each match and often yields `[]`
- Optional **snapshot before** (`snapshotBefore`, JSON boolean only; `http` / `script` / `assign`) for mutating calls (see concept map §4)
- Optional **always run** (`alwaysRun`, JSON boolean only; `http` / `script` / `assign` / `subflow`): still executes in the post-failure continue phase

Managed auth at Run: `requestValue.auth` overrides API `authConfig` when non-empty; `requestValue.headers` wins on same header name. Canvas auth chips read **`requestValue.auth` only** (no default from API when unset).

---

## Assert (`assert`)

Evaluates `data.rules[]` one by one (`CompareRuleEvaluator`); **all must pass**.  
Does not check HTTP status (that is the HTTP step). Typical rule fields: `left`, `operator` (default `eq`), `right` (placeholders allowed).

### Path dialects

| Use | Form | Notes |
|-----|------|--------|
| Assert / condition left | `http.body.data.code`, `http.body.data[?(@.cartId=='5001')].quantity` | **Latest** HTTP body in this context; non-HTTP steps do not overwrite. Supports index, filter, `[*]`, `length()`. Do **not** write JSON Schema keyword `.items` when `data` is already an array |
| By node id | `nodes.<nodeId>.http.body.data.code` | Last snapshot for that HTTP node; id only. Missing / non-HTTP → validation bar structure error; Run blocks |
| Shorthand (normalized) | `$.data.code` | Becomes `http.body.data.code` (bare `http` only, not `nodes`) |
| Extract / biz-code field | `$.data.token` | **Must start with `$`**, relative to body root |
| Other context | `flow.*` / `env.*` / `asset.*` / `http.status` / `http.duration` / `http.bodyText` | **Not** JsonPath; `http.bodyText` is the raw response text |

Forbidden: `http.body.$.…` (Confirm / save fails). Prefer extracts / Assign → `flow.*` for passing fields into later requests.

### Operators

UI: `eq/ne/gt/gte/lt/lte/contains/not_contains/exists`.  
Aliases: `equals`/`==` → `eq`; `notempty`/`not_empty` → `exists` (do not invent `notempty` in UI).

Collection semantics: `exists` requires non-empty collection; `eq` unboxes only when size is exactly 1; `contains` on a list passes if **any** element matches. Prefer `http.body.data[?(@.cartId=='5001')]` + `exists` when `data` is already an array (never `data.items[…]`). Design-time: confirming an **assert/condition** Staging unit hard-blocks only statically clear left mistakes (`.items` / `http.body.$.…`); empty schema or unmatched fields stay **silent** until Run fails. Missing upstream hard-blocks **that unit** (edge confirm is not blocked by the assert gate). AI submit / **save** still run the structural gate. Response **examples are for humans** (property-panel soft trial may highlight empty results) and do **not** hard-block.

---

## Condition (`condition`)

Scans `data.branches[]` in order IF → ELIF → ELSE:

- **if / elif**: hit when every entry in `conditions[]` is true (AND)
- **else**: fallback when nothing earlier matched

Matched branch continues when it has a non-empty `target` (next node id); without `target`, the flow ends normally. Result is stored on the step as `branchTaken` (`branchId` / `kind`).

---

## Assign (`assign`)

Applies `data.assignments[]` to the **`flow` scope only**:

| op | Behavior |
|----|----------|
| `set` | Resolve placeholders in value, then overwrite |
| `add` / `sub` / `mul` / `div` | Arithmetic from current value or `ifMissing`, by `step` |

Before/after per assignment is recorded on the step. Formal Runs use **strict** placeholders: undefined tokens fail the step.

---

## Delay (`delay`)

Blocks the worker thread for `data.ms`. Cap: **60_000 ms** per step.

---

## Input (`input`)

Pauses the run for human values, writes them to `flow`, then continues from the next node. No media-preview config (open the previous HTTP step to view images).

| Field | Meaning |
|-------|---------|
| `hintText` | Message shown on the pause panel |
| `fields[]` | Inputs: `name` / `label` / `type` / `required` / `placeholder` / `defaultValue`; `select`/`multiselect` need static `options` |

`type` defaults to `text`. Allowed: `text` / `textarea` / `password` / `number` / `boolean` / `select` / `multiselect` / `date` / `datetime`. Unknown types are rejected on save.

Pause reason `await_input`; decisions: `continueWithInput` (with `inputs`) and `abort`. Unattended/CI runs pause here; use `tpl_login_captcha` for external OCR or `tpl_login_captcha_manual` for manual entry.

---

## Script (`script`)

| Field | Meaning |
|-------|---------|
| `language` | `javascript` (default) or `python` |
| `source` | Script body |
| `timeoutMs` | Timeout (normalized to a safe range) |

Runs in a GraalVM sandbox: read/write `flow`; read `env`; read/write run-local `asset` via `setAsset` (does not persist to the project library); optional controlled `ctx.http`; shared tools include ID primitives `uuid` / `snowflake` / `randomHex(n)` / `randomAlnum(n)` (`n` in 1..256). `ctx.setFlow` merges into the current Run. Failures surface as step error code + message.

Use for project-specific signing or field assembly when declarative nodes are not enough; prefer HTTP / Assign / Assert when they suffice.

---

## Subflow (`subflow`)

Collapses another flow in the same project into one step:

1. Load by `subflowId` (must share `testProjectId`); each Run uses the referenced flow’s **current** graph
2. Resolve `inputs` placeholders into the child `flow` context
3. Run the child graph in memory (fail-fast); nesting is capped (parent → child → grandchild, max **2** subflow levels)
4. Child `subflow-return` (or entry `fallbackOut`) mounts delivery on `nodes.<subflowNodeId>.out` for parent placeholders. Parent/child `flow` are isolated; share `asset`/`env`. Node `alwaysRun=true` (JSON boolean required) still runs in the parent’s post-failure continue phase. MCP: `submit_subflow_node` writes `inputs`/`alwaysRun`.
5. Attach `subflow.childSteps` for Run UI and MCP `get_run_failure`

Platform **subflow templates** (login / OAuth / captcha, …) can be forked and parameterized.

---

## Design tips

1. **Happy path:** HTTP (`project`) → Assert; variables via extracts / Assign.
2. **Branches:** wire Condition arms carefully before merge; extract complex arms into subflows.
3. **Reuse:** multi-step auth → Subflow; parent maps `inputs`, then reads `nodes.<id>.out` (auth model: [project-summary.en.md](./project-summary.en.md)).
4. **Escape hatch:** signing / dynamic assembly → Script; keep scripts short and testable.
5. **Destructive writes:** `snapshotBefore` + env allows restore; don’t parallelize the same env.

See also: [project-summary.en.md](./project-summary.en.md) · [ai-staging.en.md](./ai-staging.en.md) · [flow-variables-and-values.en.md](./flow-variables-and-values.en.md) · [deploy.en.md](./deploy.en.md) · [mcp.en.md](./mcp.en.md) · [demo AI prompts](https://github.com/qualitest-hq/qualitest-demo-mall/blob/main/docs/ai-test-flow-prompts.md).
