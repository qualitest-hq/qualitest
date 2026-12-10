# 跑流变量与 HTTP 测值

> 跑一条测试流时，两件事别混：**`{{…}}` 变量从哪取值**，以及 **HTTP 节点最终发出什么参数**（接口默认 vs 节点覆盖）。  
> 英文：[flow-variables-and-values.en.md](./flow-variables-and-values.en.md)

断言 / Extract 的另一种写法见 [test-flow-nodes.md](./test-flow-nodes.md)。素材库结构见 [assets.md](./assets.md)。

---

## 1. `{{…}}` 怎么写

正式 Run 解析 **严格**：变量不存在 → `TF_PLACEHOLDER_UNDEFINED`。调试台发送前按当前环境与素材库做宽松替换（未定义当空串），并在响应区提示未解析的占位路径。需要登录的接口会在调试台 Headers 里显示一行托管鉴权头（如 `Authorization: Bearer {{asset.clientAuth.token}}`），不能删、不能改，取消勾选则这趟不发送。

### 调试 vs 跑流：缺变量时为什么结果不同

该不同的是**场景策略**（调试先看长相、正式避免假绿），不是路径写法。两边写法同一套 `{{作用域.路径}}`。

| 场景 | 缺 `{{…}}` 时 | 用户可见 |
| ---- | ------------- | -------- |
| 调试台发请求 | 未定义 → 空串，仍发出 | 响应区「占位符未解析：…」；业务侧可能 401 |
| 正式 Run · HTTP / Assign / 子流输入 | **严格** → 失败 | `TF_PLACEHOLDER_UNDEFINED` |
| 正式 Run · 断言 / 条件**右值** | 偏宽松（缺值当空） | 比较按空串继续；**有意**不与 HTTP 同严 |

何时会觉得「调试发出了、跑流却报错」——前提：请求里**真的写了** `{{…}}`，且当时上下文**没有**对应值：

1. **流依赖上游写出的值，调试台没有这段上游**  
   例如 `Authorization: Bearer {{asset.clientAuth.token}}` / `{{flow.token}}`。调试单发下游、没先登录 → 空串仍发出（可能业务 401，平台不拦）；整图跑流登录没写上/抽错 → 严格失败。
2. **场景入参 / 素材当时是空的**  
   `{{in.body.orderId}}`、`{{asset.xxx}}`：调试未填 → 空串仍发；跑流 `inSeed`/素材缺 → 严格失败。
3. **托管鉴权头勾着但 token 还没有**  
   调试宽松成空 Bearer 仍可能发出（或取消勾选则本趟不带）；跑流 inherit 补头后缺值严格失败。

**不算这类对比：** 调试已改成字面量真 token、或取消了占位托管行，而跑流仍用 `{{…}}`——两边请求内容本来就不同。

语法：`{{作用域.路径}}`（双花括号）。

| 作用域 | 含义 | 示例 |
| ------ | ---- | ---- |
| `in` | 本次 Run 入参（场景 / 开放请求 / 子流父灌入） | `{{in.body.orderId}}` |
| `out` | 定稿出参（返回晋升后；含 `status` / `headers` / `body`） | `{{out.body.code}}` |
| `flow` | 本条 Run 里产生的业务变量 | `{{flow.token}}`、`{{flow.out}}`（Assign 打包的回包对象） |
| `env` | 当前测试环境变量（可 extract 回写）；**Base URL 除外** | `{{env.region}}`；`{{env.baseUrl}}` 仅读 bootstrap 注入值 |
| `asset` | 项目素材库（Run 启动拷入内存；extract 默认可回写；`persist:false` / `ctx.setAsset` 只改本 Run） | `{{asset.clientAuth.password}}`、`{{asset.cover.storagePath}}` |
| `http` | 本上下文**最近一次** HTTP 响应快照 | 多用于断言；中间非 HTTP 节点不覆盖 |
| `nodes` | 按画布节点 id 引用该节点 HTTP 快照或挂载的 `out` | `{{nodes.123.http.body.data.code}}`、`{{nodes.sub1.out.body.code}}` |

`in` / `out` / `flow` **三桶分离**：不要把入参写进 `flow`，也不要把业务变量当作出参交付源（交付前先经 `http-return` / `subflow-return` 的 `from` 晋升到 `out`）。

`flow` / `env` / `asset` 一律 **点分路径**（不是 JsonPath）：写与读同一条，如 extract 目标 `flow.order.id` ↔ `{{flow.order.id}}`。文件上传引用磁盘路径：`{{asset.<key>.storagePath}}`。

**Base URL**：权威在环境列 `env_url`（环境管理 / `upsert_project_env` 的 `envUrl`）。禁止经 `env_variables` 或 extract 写入 `env.baseUrl`；跑流仍注入只读 `{{env.baseUrl}}` 供拼 URL。

---

## 2. `flow` 变量从哪来

设计期检查「token 有没有来源」时，也认下面这些：

| 来源 | 说明 |
| ---- | ---- |
| HTTP **extracts** | 从响应抽到 `flow` / `env` / `asset`（完整路径；asset/env 可 persist 回写） |
| **Assign** 节点 | 写入 `flow` |
| **Subflow** 定稿 | 子图 `subflow-return` 的 `from` 晋升后挂父 `nodes.<子流节点id>.out`（与父子步成败分离；失败后父仍可读） |
| **Subflow** 输入 | 子流节点 `inputs`：在父上下文解析后写入子 `flow`（父子 `flow` 默认不共享） |
| 场景 **inSeed** | Run 开始前灌 `ctx.in`；占位符 `{{in.*}}`；可用于预置 token 等，不要塞明文口令 |

登录 extract 应对齐项目 Profile 托管头占位符（如 `{{asset.adminAuth.token}}`）。登录口由节点 extracts 与 Profile `headerValueTemplate` 对齐推断。

---

## 3. HTTP 结构与测值

**结构**只在接口上：method、apiPath、参数名/类型/必填、`body.mode` 与 schema。绑定该接口的节点开跑和再打开都用这份结构。在节点弹窗里改这些，写回所绑接口；同一接口被多条流引用时，改一处处处生效。外联 HTTP（无 `testProjectApiId`）没有接口可同步，只用节点自己的 URL / method / body。

**测值分开存。** 接口试填在 `request_value` 列（调试台读）；节点试填在 `data.requestValue`（跑流**只读节点**，不回落接口）。桶：`headers` / `cookies` / `auth` / `query` / `path` / `body`。换绑接口时前端一次性深拷贝接口 `requestValue` 与脚本到节点；之后各自维护。换账号、换环境用 `{{asset.*}}` / `{{env.*}}`。

保存接口时，参数行上的值和 JSON 示例先从定义里拆出去，单独存成试填值。定义里只留参数名、类型、是否必填和 schema。空着的格子不会把库里已有的试填值删掉。这一步只在服务端做。节点弹窗把结构写回接口时，先去掉行上的值和 `json.example`，所以不会把节点试填值写进接口。

```text
调试台：用接口试填值填进参数行编辑 → 保存时服务端拆出试填值
跑流：用节点试填值填进接口定义（不改 body.mode）→ 严格解析 {{…}} → HttpWirePacker 拼 URL 和请求头
```

调试发出前的 URL、query、path、Cookie 也走 `HttpWirePacker`（`POST /test/http-wire`）。占位符仍在前端宽松替换（未定义当空串）。跑流占位符未定义则 `TF_PLACEHOLDER_UNDEFINED`。

`body.mode` 决定发不发正文。有正文但 mode 为 none 或空，则不发。跑流的 JSON 正文读节点试填值里的正文，不读定义上的示例。

---

## 4. 口令与场景账号放哪

| 场景 | 推荐 |
| ---- | ---- |
| 主测号、可复用 | 素材库 + `{{asset.*}}` |
| 失败用例（停用号、错密码） | 节点 **字面量**；配合「预期业务拒绝」模板 |
| 调试跳过登录 | inSeed / 素材库预置 token，或探活分支跳过登录 HTTP |

---

## 5. 别和断言 / Extract 混写

| 用在哪 | 写法 |
| ------ | ---- |
| 请求参数、Header、Body | `{{flow.token}}` / `{{asset.*.token}}` / `{{env.*}}`（入参传递优先 extract → `flow`，少用 `nodes.*`） |
| HTTP 节点 **extract**、业务码字段 | 以 **`$` 开头**的 JSONPath，如 `$.data.token` |
| 断言 / 条件左值 | `http.body.data.code`，或简写 `$.data.code`；延迟核对更早 HTTP 用 `nodes.<节点ID>.http.body…` |

禁止：`http.body.$.…`。`nodes.` 只认节点 **id**（不认显示名）；目标不存在或不是 HTTP → 画布顶部**校验条**报错。细节见节点文档。

---

## 6. 常见报错

| 现象 | 先查 |
| ---- | ---- |
| `TF_PLACEHOLDER_UNDEFINED: {{…token…}}` | 是否已有对应凭证来源（extract / inSeed / env）；登录口是否误补 Bearer |
| 调试发出了、跑流报 `TF_PLACEHOLDER_UNDEFINED` | 有意分轨（正式更严）；见上文「调试 vs 跑流」三场景；两边请求内容是否其实不同 |
| HTTP 200 但业务码失败 | 失败用例是否应关「业务 Code 校验」 |
| 某字段没出现在请求里 | 试填值放错位置（请求头、query、path、正文）；或该位置的值不是对象 |
| 文件变成普通字符串 | form-data 该行 `type=file`，且值为 `{{asset.*.storagePath}}` |
