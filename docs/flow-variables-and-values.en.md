# Flow variables & HTTP test values

> Two topics in one place: where **`{{…}}` resolves**, and how an **HTTP node’s final request** is built (API defaults vs node overrides).  
> Chinese: [flow-variables-and-values.md](./flow-variables-and-values.md)

Assert / extract dialects: [test-flow-nodes.en.md](./test-flow-nodes.en.md). Asset library: [assets.en.md](./assets.en.md).

---

## 1. Writing `{{…}}`

Formal Run is **strict** (undefined → `TF_PLACEHOLDER_UNDEFINED`). The debug console resolves `{{env.*}}` / `{{asset.*}}` / `{{flow.*}}` leniently before send and warns when a placeholder is empty. APIs that need auth show a managed header row (for example `Authorization: Bearer {{asset.clientAuth.token}}`): it cannot be deleted or edited, and unchecking it omits the header for that send.

### Debug vs Run: why missing variables behave differently

What differs is **scene policy** (debug wants to see the wire shape; formal Run must not go green on missing values)—not the path syntax. Both use the same `{{scope.path}}`.

| Scene | When `{{…}}` is missing | What you see |
| ----- | ----------------------- | ------------ |
| Debug console send | Undefined → empty string; still sent | Response pane “unresolved placeholders”; SUT may return 401 |
| Formal Run · HTTP / Assign / subflow inputs | **Strict** → fail | `TF_PLACEHOLDER_UNDEFINED` |
| Formal Run · assert / condition **right** | Lenient (missing → empty) | Compare continues with empty; **intentional**, not as strict as HTTP |

When it feels like “debug sent it, Run failed”—only if the request **actually contains** `{{…}}` and the context has **no** value yet:

1. **Flow depends on an upstream write that debug never ran**  
   e.g. `Authorization: Bearer {{asset.clientAuth.token}}` / `{{flow.token}}`. Debug-firing the downstream alone without login → empty string still goes out (SUT may 401; platform does not block). Full-graph Run with missing/wrong login extract → strict failure.
2. **Scenario input / asset is empty at that moment**  
   `{{in.body.orderId}}`, `{{asset.xxx}}`: debug with nothing filled → empty still sent; Run with missing `inSeed`/asset → strict failure.
3. **Managed auth header checked but token not ready**  
   Debug may send an empty Bearer (or uncheck to omit this send); Run with inherit inject then missing value → strict failure.

**Not this comparison:** debug already replaced the placeholder with a literal token, or unchecked the managed row, while Run still uses `{{…}}`—the two requests are simply different.

| Scope | Meaning | Example |
| ----- | ------- | ------- |
| `flow` | Variables in this Run | `{{flow.token}}`, `{{flow.orderId}}` |
| `env` | Current test environment | `{{env.baseUrl}}` |
| `asset` | Project asset library | `{{asset.clientAuth.password}}` |
| `http` | **Latest** HTTP snapshot in this context | Mostly asserts; non-HTTP steps do not overwrite |
| `nodes` | HTTP snapshot keyed by canvas node id | `{{nodes.123.http.body.data.code}}` (asserts) |

Assets use **dot** paths; files use `{{asset.<key>.storagePath}}`.

---

## 2. Where `flow` comes from

HTTP **extracts**, **Assign**, child-graph extracts (shared `asset`), scenario **inSeed** (preloads `ctx.in`; no plaintext passwords). Subflow delivery is read via `nodes.<id>.out`, not copied into parent `flow`.

---

## 3. Where HTTP request values come from

Debug console uses API `testValueConfig.request` (buckets: `headers` / `query` / `path` / `body`).
Flow run uses only the node’s **`requestValue`** (same four buckets) → resolve `{{…}}` → send.

`body.mode` decides whether a body is sent. Structural `json.example` is sample / debug edit scratch (cleared on peel); flow run JSON body is read straight from the four-bucket `body` (not written back into structure).

---

## 4. Passwords & scenario accounts

Reusable accounts: assets + `{{asset.*}}`. Failure cases: **literals** on the node. Skip-login debug: inSeed / asset token / probe branch.

---

## 5. Not the same as assert / extract syntax

| Use | Form |
| --- | ---- |
| Request params | `{{flow.token}}` / `{{asset.*.token}}` / `{{env.*}}` (prefer extract → `flow` for inputs) |
| Extract / biz-code | `$.data.token` |
| Assert left | `http.body…` (latest HTTP) or `nodes.<nodeId>.http.body…` (by node id); `$…` → `http.body…` |

Invalid / missing `nodes.<id>` → canvas validation bar (structure).

---

## 6. Typical errors

| Symptom | Check first |
| ------- | ----------- |
| `TF_PLACEHOLDER_UNDEFINED: {{…token…}}` | Missing source (extract / inSeed / env); wrong-side Bearer |
| Debug sent it, Run reports `TF_PLACEHOLDER_UNDEFINED` | Intentional split (formal is stricter); see “Debug vs Run” above; confirm both sides still use the same `{{…}}` |
| Missing field on the wire | Bad `requestValue` bucket shape |
| File became a plain string | form-data row `type=file` + `{{asset.*.storagePath}}` |
