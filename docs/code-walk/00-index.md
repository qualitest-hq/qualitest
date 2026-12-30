# 质衡业务代码走读

> **用途**：按模块过代码，知道功能落在哪；同时标出哪些复杂该留、哪些重复该收、哪些大文件该拆，方便以后减复杂度、好维护。  
> **范围**：质衡测试业务。若依底座（用户 / 角色 / 菜单 / 监控 / 定时 / 代码生成）不在课表。  
> **分工**：概念看 [project-summary.md](../project-summary.md)；修时下钻看 [business-modules.md](../business-modules.md)；字段形状看各专文。本目录回答三件事：打开哪些文件、边界在哪、哪里值得简化。

路径均相对仓库根 `qualitest/`。字母与 [business-modules.md](../business-modules.md) 对齐；`00` 是产品路径上的门禁，`Z` 是过完全部模块后的交界复查。走读路径里的文件名可点击，会打开对应源码。

---

## 怎么读

1. 先读本页，再读 [00-runtime.md](./00-runtime.md)。后面每一堂都默认你已经知道 Web JWT 和项目 Token 怎么进门。
2. 按下面「课表顺序」读，不要按文件名字母序。后一堂会引用前一堂已经建立的表和权限。
3. 每一堂按文内「走读路径」打开文件。文件名是链接，在编辑器里 Ctrl+点击即可跳到源码。标了 **必读** 的跟完主流程；**扫一眼** 的看入参出参即可；**先跳过** 的等真改到再打开。
4. 读的时候前后端对着看：页面点一下，跟到 Controller，再跟到 Service 和表。
5. 形状、方言、Staging 细则以专文为准，走读文里不抄 JSONC。
6. 一堂过完，用文末问题自测。答不上来就回到主流程再走一遍。再看该堂「减复杂度」：每条都写了现在怎样、若做错会怎样。**留**是分层；**收**是还没合成的重复答案；**已收**是已经合成、以后改代码仍要守住的现状。拿不准时回 [Y-simplify.md](./Y-simplify.md) 第 0 节：两处是在回答同一个问题就收，回答不同问题就留。

建议节奏：CRUD 模块一次过完；L / M / Q 拆成两次（先入口和落盘，再引擎或 Agent）。

---

## 课表顺序

| 序 | 文件 | 过完应能回答 |
|---|---|---|
| 0 | [00-index.md](./00-index.md) | 课表怎么用、和现有 docs 怎么分工 |
| 1 | [00-runtime.md](./00-runtime.md) | Web 请求和 IDEA/MCP 请求分别靠什么进门 |
| 2 | [C-project.md](./C-project.md) | 项目是隔离边界；`test_project` 一行上哪些列归 C |
| 3 | [D-member.md](./D-member.md) | 谁能进项目、项目内权限在哪校验 |
| 4 | [K-user-setting.md](./K-user-setting.md) | 每人每项目记住哪个环境、Token 落在哪 |
| 5 | [E-env.md](./E-env.md) | `baseUrl` / 环境变量 / 还原总闸 / 跑流排队维度 |
| 6 | [U-file.md](./U-file.md) | 上传后路径写进哪段业务 JSON |
| 7 | [J-asset.md](./J-asset.md) | 素材权威列是什么、三种合并策略谁在用 |
| 8 | [F-api.md](./F-api.md) | 接口结构列和测值列怎么分仓 |
| 9 | [T-debug.md](./T-debug.md) | 调试台怎么组包、发出去 |
| 10 | [G-import.md](./G-import.md) | IDEA/MCP 导入怎么幂等写入接口表 |
| 11 | [H-auth.md](./H-auth.md) | Profile、接口 mode、运行期补头各管哪一层 |
| 12 | [I-template.md](./I-template.md) | 模板 Apply 往项目里种哪些东西 |
| 13 | [L-flow.md](./L-flow.md) | 图权威在哪、保存怎么做乐观锁 |
| 14 | [M-run.md](./M-run.md) | 一次 Run 怎么触发、一步怎么落库 |
| 15 | [N-suite.md](./N-suite.md) | 套件怎么编排多次 Run、运行中心看什么 |
| 16 | [O-openhttp.md](./O-openhttp.md) | 开放入站如何从 `http-entry` 找到图 |
| 17 | [P-plugin.md](./P-plugin.md) | 包装、挂载、环境启用、节点调用各管一层 |
| 18 | [R-llm.md](./R-llm.md) | 厂商/模型怎么配、运行时怎么解析到上游 |
| 19 | [Q-ai.md](./Q-ai.md) | 半自动 Staging 确认后图何时才落库 |
| 20 | [S-mcp.md](./S-mcp.md) | MCP 工具范围由谁决定、写流何时落库 |
| 21 | [A-dashboard.md](./A-dashboard.md) | 首页数字从哪些表聚合、如何按成员过滤 |
| 22 | [Z-junctions.md](./Z-junctions.md) | 改交界行为时该盯哪几处权威 |
| 23 | [Y-simplify.md](./Y-simplify.md) | 哪些该留、哪些该收、哪些该拆，以及为什么 |

建议勾选：

```text
[ ] 00  [ ] runtime  [ ] C  [ ] D  [ ] K  [ ] E
[ ] U   [ ] J        [ ] F  [ ] T  [ ] G  [ ] H  [ ] I
[ ] L   [ ] M        [ ] N  [ ] O
[ ] P   [ ] R        [ ] Q  [ ] S  [ ] A  [ ] Z  [ ] Y
```

---

## 每一堂的骨架

1. 过完应能回答的问题  
2. 拥有的事实  
3. 走读路径（必读 / 扫一眼 / 先跳过）  
4. 主流程  
5. 交界  
6. 维护时先查  
7. 减复杂度（留 / 收 / 已收 / 拆，并写清为什么）  
8. 对照文档  
9. 自测  

---

## 和现有文档

| 文档 | 角色 |
|---|---|
| [project-summary.md](../project-summary.md) | 对象、事实分层、主链路、鉴权概念 |
| [business-modules.md](../business-modules.md) | 模块职责、交界原则、修时路径 |
| **本目录** | 打开哪些文件、按什么顺序读；[Y-simplify.md](./Y-simplify.md) 说明该留、该收的原因 |
| 各专文 | 字段形状；读到对应步骤再打开 |

主链路（读 C 之前先在脑子里过一遍）：

```text
登录进项目 → 配环境 / 鉴权 / 素材
  → 接口入库（Web / IDEA / MCP / 模板）
  → 调试台单发
  → 画布改流（人手或 AI Staging）
  → 保存 graphJson
  → Run / 套件 / 开放入站
```
