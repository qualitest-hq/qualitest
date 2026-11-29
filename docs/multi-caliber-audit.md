# 多口径 / 职责重叠审计

> **状态**：核实修订（2026-11-29）· 测值模型 / mode·body 叠层夹具 / 试算左值 unbox / 占位松严用户文档 / 图契约·鉴权展示·alwaysRun（原 §5）**已落地并移出本稿**；下文仅余另批。  
> **范围**：主仓 `qualitest`（质衡平台）。  
> **相关**：[flow-variables-and-values.md](./flow-variables-and-values.md) · [project-summary.md](./project-summary.md) · [flow-contract-2.0.md](./flow-contract-2.0.md) · [ai-staging.md](./ai-staging.md)

「修 A 炸 B」常见原因：同一业务事实在**调试台 / 正式跑流 / 画布试算 / AI·MCP** 多处各自裁决。口诀：**该不同的是场景策略；不该不同的是同一种业务语义的解释。**  
**不是**要把调试台和跑流合成一条链路。

---

## 1. 边界：不会合太过

| 有意分轨（保留） | 业务上为何合理 |
|------------------|----------------|
| 测值从哪来 | **调试**用接口测值；**跑流**用节点测值（一份，薄节点可种子自接口） |
| 缺变量怎么办 | 调试宽松发出；正式跑流缺 `{{…}}` 严格失败（说明见 [flow-variables-and-values.md](./flow-variables-and-values.md)） |
| 鉴权何时出现 | 设计 strip / 调试可选 / 开跑注入——三阶段不要合成一步；画布卡片只展示已配置 mode/Profile，不猜开跑带谁 |
| 上传文件形态 | 调试选本地文件；跑流用素材库路径 |
| 图能不能存/跑 | 画布地板拦脏 JSON；开跑以服务端门禁为准 |

**修法总原则：** 同语义以跑流（后端）为准；实现可两份靠共享夹具锁齐；有意分轨只改文档/提示。

---

## 2. 仍开着的用户问题

| 用户问题 | 归类 | 优先级 | 怎么处理 |
|----------|------|--------|----------|
| 同样叠法/装箱，调试与跑流结果却不同？ | 无意漂移 | P0 | 装箱细则其余项 + 发线分槽（§3） |
| 面板断言试算过了，跑流断言挂？ | 无意漂移 | P0 | 完整比较矩阵 / asset fieldPath（§4） |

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
  end
```

---

## 3. P0 · 装箱细则 / 发线分槽 / 测值 ×N

**已落地（勿回滚）：** 四桶 `requestValue`、弃补丁、跑流只读节点、mode 不擅自升格、`http-overlay-cases` mode/body 夹具。

**仍待：**

1. 装箱细则其余项（Cookie / path / `%20` 等）；`IssuedHttpWireParityTest` 目前仍主要锁后端——修一侧应能红另一侧。
2. 发线分槽深修（少复用结构字段名 `example`，减少残留 vs 测值同槽混淆）。
3. 接口测值 ×N。

AI/手写写错桶或写在 `requestValue` 根上：结构能识别的杂项按参数名抬桶，否则可能丢——改规则时补夹具。

**不做：** 调试发线改走后端 builder；本审计不重拆表结构。

**锚点：** `RequestValueSupport` ‖ `requestValue.ts` / `peelTestValueConfig.js` · `TestProjectApiEffectiveConfigResolver` · `FlowHttpRequestBuilder` ‖ `useApiDebugSend.js` · `ApiTestValuePeelSupport`

---

## 4. P0 · 比较矩阵 / asset fieldPath

**已落地（勿回滚）：** 属性面板断言试算左值 `unboxSingleton` 与跑流对齐；共享 `trialLeftCases`。

**仍待：**

- 完整比较矩阵扩覆盖；不合并模块、不大迁单一引擎。
- `asset` fieldPath 读写：先文档写清；要嵌套写入另立。

**锚点：** `CompareRuleEvaluator` ‖ `compareRule.ts` · `JsonPathFacade` ‖ jsonpath-plus · `AssertPathDesignGate` / `GraphJsonValidator` ‖ `jsonPathTrial.ts` · `ExtractApplicator` ‖ `extract.ts`

---

## 5. P2 · 明确不修（整合意义上）

| 主题 | 态度 |
|------|------|
| 调试与跑流合成一条发线路 | 不做 |
| 占位统一成一种严格度 | 不做 |
| 分层布局像素级一致 | 不做 |
| `session` 进 `{{…}}` | 不做；产品已规定 Script 专用 |
| 画布卡片再调后端做开跑级鉴权解析 | 不做（已改为只展示配置） |
| codegen 单表统一节点目录 | 不做（已用交集强测） |

---

## 6. 落地分批（仅余）

```text
① 装箱细则其余项（Cookie/path/%20 等）+ 发线分槽深修
② 接口测值 × N
③ 完整比较矩阵 / asset fieldPath
```

任一步都不依赖通道合并。
