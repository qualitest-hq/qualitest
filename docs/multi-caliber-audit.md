# 多口径 / 职责重叠审计

> **状态**：核实修订（2026-11-29）· §3 测值模型**已落地**；§8 ② mode/body 叠层夹具**已落地**；§8 ③ 试算左值 unbox 对齐（`trialLeftCases`）**已落地**；装箱细则其余项、§4 文档、§5 其余、×N、§6 等仍另批。  
> **范围**：主仓 `qualitest`（质衡平台）。  
> **相关**：[flow-variables-and-values.md](./flow-variables-and-values.md) · [project-summary.md](./project-summary.md) · [flow-contract-2.0.md](./flow-contract-2.0.md) · [ai-staging.md](./ai-staging.md)

「修 A 炸 B」常见原因：同一业务事实在**调试台 / 正式跑流 / 画布试算 / AI·MCP** 多处各自裁决；文档有时还写成「同一套」。本文分清**有意分轨**与**无意漂移**，并记下建议修法——**不是**要把调试台和跑流合成一条链路。

口诀：**该不同的是场景策略；不该不同的是同一种业务语义的解释。**

---

## 1. 边界：不会合太过

调试（试接口、改测值、宽松占位）与跑流（图上下文、严格占位、节点测值、鉴权注入）**场景本来就不同**。

| 有意分轨（保留） | 业务上为何合理 |
|------------------|----------------|
| 测值从哪来 | **调试**用接口测值；**跑流**用节点测值（一份，薄节点可种子自接口）——来源可以不同 |
| 缺变量怎么办 | 调试先发出去看响应；正式跑流缺 `{{token}}` 应失败，避免假绿 |
| 鉴权何时出现 | 设计图不落死托管头；调试可选手动带；开跑再按 Profile 注入 |
| 上传文件形态 | 调试选本地文件；跑流用素材库路径 |
| 图能不能存/跑 | 画布地板拦脏 JSON；能不能开跑以服务端门禁为准 |

**无意漂移**才要盯：产品（或旧文档）声称「同一种语义」，前后端各写一份实现却静默分叉。

**修法总原则：**

1. 同语义以**跑流（后端）**为准——调试前端向它对齐，或 UI 标明「仅预览、以开跑为准」。
2. 实现继续两份可以——靠共享夹具锁「同输入 → 同语义输出」，不抽共享运行时。
3. 有意分轨只改文档/提示——不改严格度、不合通道、不把三阶段鉴权合成一步。

---

## 2. 用户问题总表

| 用户问题 | 业务期望 | 归类 | 优先级 | 怎么处理 |
|----------|----------|------|--------|----------|
| 同样叠法/装箱，调试与跑流结果却不同？ | 来源可不同；规则应一致 | 无意漂移 | P0 | §3 mode 已浅修；装箱夹具另批 |
| 调试缺变量仍发出，跑流却报错？ | 可以——正式更严 | 有意分轨 | **P1** | 文案/提示说清（见 §4） |
| 面板断言试算过了，跑流断言挂？ | 试算=预览跑流，不该对不上 | 无意漂移 | P0 | 左值 unbox 已对齐（§5 切片）；完整矩阵另批 |
| 卡片写 client，开跑却带 admin？ | 当事实则对齐；仅提示则改文案 | 展示口径 | P1 | 二选一做干净（§6.2） |
| 画布能配，AI 写了被剥？ | 同一图契约 | 目录漏改 | P1 | 交集强测（§6.1） |
| 勾了失败后继续仍提前停？ | 勾选应生效 | 允许集漏改 | P1 | 补测允许 type（§6.3） |

```mermaid
flowchart TB
  subgraph intentional [有意分轨_只改文档提示]
    A1[测值来源不同]
    A2[缺变量调试放行跑流失败]
    A3[鉴权设计调试开跑分阶段]
  end
  subgraph accidental [无意漂移_对齐语义加夹具]
    B1[叠层装箱同语义分叉]
    B2[试算与跑流读字段不一致]
    B3[鉴权展示与开跑不一致]
    B4[画布与AI认的字段不一致]
  end
```

---

## 3. P0 · 「这条请求最终长什么样」——测值与装箱

### 3.1 业务（已拍定并落地）

- **接口测值**：调试台填空；拖节点时可作**种子拷贝**；不是跑流第二真相源。近前单份；日后可 ×N（另批）。
- **节点测值**：流上这一跳**只存一份**完整测值；跑流**只读节点测值**（+ `{{asset/env/flow}}`）；薄节点未写时回落接口测值。
- **变化**：改节点，或靠素材/环境占位；不靠「相对接口默认的补丁」静默继承。
- **mode**：决定发不发 body；有正文但 `mode=none/空` → **不发**。保存/peel 写妥 mode，叠回**不**擅自升格。

### 3.2 目标词表（四桶）

```text
testValueConfig.request.{ headers, query, path, body }  // 接口测值
node.data.requestValue.{ headers, query, path, body }   // 节点测值（单数一份）
request_config.body.mode                                // 正文形态
request_config.body.json.example                        // 仅结构样例/编辑暂存；发线叠测值时写入，结构层 peel 清空
```

`headers` / `query` / `path` 按部位分桶（与台本屏分栏对齐）；form/urlencoded 字段值归 `body`。  
旧键 `requestValueOverrides` / `paramDefaults` / 测值侧 `bodyExample` **已删除，无双读兼容**。

### 3.3 曾有的坑（已修）

- 前端叠回曾擅自 `none→json`，后端不改 mode → 调试有 body、跑流没有（已去掉升格；peel 有正文时写妥 `mode=json`）。
- 旧差分叠层 / 混装 `paramDefaults` 已废弃，改为节点一份四桶 `requestValue`。

### 3.4 仍可能踩的坑（未全消）

- 修一侧装箱规则，另一侧 CI 不红（`IssuedHttpWireParityTest` 目前仍主要锁后端）。
- AI/手写把字段写错桶或写在 `requestValue` 根上：结构能识别的杂项会按参数名抬桶，否则可能丢。
- 结构槽 `json.example` 仍兼「编辑暂存」与「叠回后发线正文」——长期发线分槽深修另批。

### 3.5 实现锚点（前后端各一份，不合通道）

| 职责 | 跑流（后端） | 调试台（前端） |
|------|--------------|----------------|
| 四桶读写 | `RequestValueSupport` | `requestValue.ts` / `peelTestValueConfig.js` |
| 接口有效配置（调试） | `TestProjectApiEffectiveConfigResolver.resolve` | 调试台叠接口测值 |
| 跑流 issued | 同 Resolver：`issuedRequestConfig`（节点测值；薄节点回落接口） | — |
| 装箱 | `FlowHttpRequestBuilder` | `useApiDebugSend.js` |
| peel 落库 | `ApiTestValuePeelSupport` | 同文件前端 peel |

### 3.6 本批已落地 / 另批

**本批已做：** 四桶改名、弃补丁落盘、跑流只读节点、mode 浅修、旧键删干净。  

**另批仍待：**

1. 装箱细则其余项（Cookie/path/%20 等；mode/body 叠层夹具已做）。
2. 发线分槽深修（少复用结构字段名 `example`，减少残留 vs 测值同槽混淆）。
3. 接口测值 ×N。

**不做：** 调试发线改走后端 builder；本审计不重拆表结构。

---

## 4. P1 · 「变量取得到吗」——占位符（有意分轨）

### 4.1 业务在说什么

有值就替换。调试常还没跑登录，缺变量时仍想先看请求长相；正式跑流缺关键变量应失败。

正式 Run：**严格** → `TF_PLACEHOLDER_UNDEFINED`。  
调试台：**宽松** → 未定义当空串，响应区提示未解析路径。

同一次跑流里：HTTP/Assign 用严格；断言右值目前偏宽松（缺值当空）——若确认为产品有意，文档写明即可，**不要**为「统一」把断言也改成严格。

### 4.2 「调试缺变量仍发出、跑流却报错」何时才会有

前提：请求里**真的写了** `{{…}}`，且当时上下文**没有**对应值。

1. **流依赖上游写出的值，调试台没有这段上游**  
   例如 `Authorization: Bearer {{asset.clientAuth.token}}` / `{{flow.token}}`。调试单发下游、没先登录 → 空串仍发出（可能业务 401，平台不拦）；整图跑流登录没写上/抽错 → 严格失败。
2. **场景入参 / 素材当时是空的**  
   `{{in.body.orderId}}`、`{{asset.xxx}}`：调试未填 → 空串仍发；跑流 `inSeed`/素材缺 → 严格失败。
3. **托管鉴权头勾着但 token 还没有**  
   调试宽松成空 Bearer 仍可能发出（或取消勾选则本趟不带）；跑流 inherit 补头后缺值严格失败。

**不算这类对比：** 调试改成了字面量真 token、或取消了占位托管行，而跑流仍用 `{{…}}`——两边请求内容本来就不同。

### 4.3 怎么修（待定，未实施）

- **不改严格度。**
- 若决定改对外文档：把 §4.2 场景例子补进 [flow-variables-and-values.md](./flow-variables-and-values.md)。
- 调试未解析提示保持显眼。
- 可选：路径解析共享夹具（与严格度无关）。
- **不做：** 调试也改严格；跑流 HTTP 改宽松。

---

## 5. P0 · 「断言/条件读哪个字段」——路径与比较

### 5.1 业务在说什么

属性面板试算的产品含义是**预览跑流会怎么判**，不是调试台发请求。

### 5.2 用户会踩的坑

- 试算绿、跑流断言红（过滤器、`[*]`、单元素数组解包等）
- extract 写入 `asset` 的 `fieldPath` 与 `{{asset.a.b}}` 读取规则不一致（写入常整段单键，读取点分）
- 修一端路径引擎，另一端与设计门禁仍旧语义

### 5.3 实现锚点

- 求值：后端 `CompareRuleEvaluator` ‖ 前端 `compareRule.ts`
- JsonPath：后端 Jayway（`JsonPathFacade`）‖ 前端 jsonpath-plus
- 设计门禁：`AssertPathDesignGate` / `GraphJsonValidator` ‖ `jsonPathTrial.ts`
- Extract：`ExtractApplicator` ‖ `extract.ts`

### 5.4 怎么修

**已做（切片）：** 属性面板断言试算左值 `unboxSingleton` 与跑流比较对齐；共享 `trialLeftCases`（过滤器单命中 / 多命中 / 空命中 / 标量）。

**另批仍待：**

- 完整比较矩阵扩覆盖；不合并模块、不大迁单一引擎。
- `asset` fieldPath 读写：先文档写清；要嵌套写入另立。

---

## 6. P1 · 图契约 / 鉴权 / alwaysRun

### 6.1 「这张图允许配什么」——节点 type 与 data 键

人、AI/MCP、开跑应认同一份「能写哪些字段」目录。

**锚点：** `FlowNodeType` ‖ 前端 `nodeTypes`（校验 + 画布 defaults）‖ `FlowDesignNodeDataKeys` ‖ `flow-design-tools.json` / `mcp-protocol-tools.json` ‖ `graphAdapter.ts` 白名单 ‖ 契约默认值双端。

**怎么修：** 改字段检查清单 + 交集强测。  
**不做：** codegen 单表大一统。Staging 灌入地板可以比正式 submit 更窄（有意）。

### 6.2 「这趟带哪套登录」——鉴权

双端项目下，用户看卡片「clientAuth」易当成开跑事实。

**有意分轨：** 设计 strip / 调试可选只读行 / 开跑注入——三阶段不要合成一步。  
**口径不清：** 画布平行 pathPrefix 与开跑 `AuthHeaderResolver` 可能不一致。

**怎么修（默认）：** 画布文案降为「鉴权提示（以开跑为准）」；或展示改为消费后端解析结果。模板双派生先对照用例再决定是否收束。

### 6.3 alwaysRun / 入口返回

产品已拍「一种口径」。运行只认 `Boolean.TRUE`；允许挂载 type 在 Rules / Keys / 面板多面维护，易漏改。

门禁：业务以 `FlowGraphValidateService` 为准，前端本地仅地板；simulate 的本地入口规则**不升格**为第二套开跑权威。

---

## 7. P2 · 明确不修（整合意义上）

| 主题 | 态度 |
|------|------|
| 调试与跑流合成一条发线路 | 不做 |
| 占位统一成一种严格度 | 不做 |
| 分层布局像素级一致 | 不做 |
| `session` 进 `{{…}}` | 不做；产品已规定 Script 专用 |

---

## 8. 落地分批

```text
① 本稿 + 测值模型实现（四桶 / 弃补丁 / 跑流只读节点 / mode）  ← 已做
② mode/body 叠层共享夹具（http-overlay-cases.json）           ← 已做；装箱细则其余另批
③ §5 试算左值 unbox 对齐（trialLeftCases）                    ← 已做；完整比较矩阵 / asset fieldPath 另批
④ §4 用户文档松严说明（补 §4.2 场景例子）
⑤ 接口测值 × N
⑥ 节点字段交集强测 / 鉴权展示文案 / alwaysRun 允许 type
```

后续步骤均待产品确认；任一步都不依赖通道合并。

---

## 9. 相关代码速查

| 主题 | 后端 | 前端 |
|------|------|------|
| 测值四桶 | `…/flow/http/RequestValueSupport.java` | `…/requestValue.ts` / `peelTestValueConfig.js` |
| 叠层 / issued | `TestProjectApiEffectiveConfigResolver` | 调试 peel；画布 `httpWorkbenchUtils.ts` |
| peel | `…/api/util/ApiTestValuePeelSupport.java` | 同上 |
| 装箱 | `…/flow/http/FlowHttpRequestBuilder.java` | `…/useApiDebugSend.js` |
| 占位 | `…/flow/context/PlaceholderResolver.java` | `…/utils/flow/placeholder.ts` |
| 比较 | `…/flow/context/CompareRuleEvaluator.java` | `…/utils/flow/compareRule.ts` |
| 鉴权开跑 | `…/project/auth/AuthHeaderResolver.java` | 画布 `nodeAuthScope.ts`（展示） |
| 图校验 | `FlowGraphValidateService` / `GraphJsonValidator` | `graphValidate.ts`（地板） |
| 节点键 | `FlowDesignNodeDataKeys` | `graphAdapter.ts` 等 |
