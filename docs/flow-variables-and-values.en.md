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

## 3. HTTP structure vs test values

**Structure** lives only on the API: method, apiPath, parameter name/type/required, `body.mode`, and schema. Bound nodes run and reopen from that structure. Editing those fields in the node dialog writes them back to the bound API, so every flow that references the API sees the change. External HTTP (no `testProjectApiId`) keeps URL, method, and body on the node.

**Sample values stay in two places.** The API stores them in `testValueConfig`. The node stores them in `data.requestValue`. Each copy is split by where the value goes: headers, query, path, and body (field names `headers` / `query` / `path` / `body`). They do not overwrite each other. Dragging a node may copy the API samples onto the node once. Later edits stay on the side you edited. Account and environment changes use `{{asset.*}}` / `{{env.*}}`.

On save, the server lifts row values and the JSON example off the definition and stores them as sample values. The definition keeps the parameter name, type, required flag, and schema. A blank cell does not delete a sample already stored. The node dialog strips row values and `json.example` before writing the definition back, so node samples are not copied onto the API.

```text
debug: fill the editor from the API samples → server splits samples out on save
run: fill the API definition from the node samples (body.mode unchanged) → strict {{…}} → HttpWirePacker builds the URL and headers
```

Debug URL, query, path, and Cookie packing also uses `HttpWirePacker` (`POST /test/http-wire`). An undefined placeholder becomes an empty string in the debug console. A flow run fails with `TF_PLACEHOLDER_UNDEFINED`.

`body.mode` decides whether a body is sent. A body with mode none or blank is not sent. A flow run reads the JSON body from the node sample, not from the example on the definition.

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
| Missing field on the wire | Sample value is in the wrong place (headers, query, path, or body), or that place is not an object |
| File became a plain string | form-data row `type=file` + `{{asset.*.storagePath}}` |
