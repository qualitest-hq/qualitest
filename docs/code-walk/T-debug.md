# T · 调试 HTTP 与请求脚本

> 课表第 9 堂。调试台单发请求、前后置脚本试跑。与跑流共享装箱模型，发送编排不同。

## 过完应能回答

1. 调试发送有哪两种 transport，开关存在哪？  
2. 托管鉴权头是谁算出来的？转发服务会不会再补一次？  
3. 装箱规则改了，跑流会不会一起变？

## 拥有的事实

- 草稿来自接口详情 overlay 后的结构 + 库中 [requestValue.ts](../../qualitest-ui/apps/web/src/views/project/testProject/utils/requestValue.ts)（堂 F）。  
- 发送方式：`test_project.debug_http_transport` = `browser` 或 `browser-java-forward`。  
- 托管头是详情字段 `managedAuthHeader`，读时计算，不落库。  
- 单次 wire 结果不落库。  
- 装箱在服务端 [HttpWirePacker.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/HttpWirePacker.java)；占位符由**浏览器**宽松替换（未定义当空串）。跑流是先严格替换再装箱。

调试接口走登录 JWT，前缀 `/test`，不走项目 Token。装箱、转发、前后置脚本的请求体带 `testProjectId`，并验当前项目的 `api:view`。

## 走读路径

**必读**

1. [TestHttpForwardController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/test/TestHttpForwardController.java)
2. [TestApiScriptController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/test/TestApiScriptController.java)
3. [DebugHttpForwardServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/api/service/impl/DebugHttpForwardServiceImpl.java)
4. [HttpWirePacker.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/HttpWirePacker.java)
5. [ApiDebugTab.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ApiDebugTab.vue)
6. [useApiDebugSend.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useApiDebugSend.js)
7. [apiDetailRequestWorkbench.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/apiDetailRequestWorkbench.js)
8. [httpWire.js](../../qualitest-ui/apps/web/src/api/test/httpWire.js)
9. [debugTransport.js](../../qualitest-ui/apps/web/src/transport/debugTransport.js)
10. [debugHttpTransport.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/debugHttpTransport.js)
11. [debugManagedAuthRow.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/debugManagedAuthRow.js)

**扫一眼**

- [HttpBodyPacker.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/HttpBodyPacker.java)、[HttpEgressAllowlist.java](../../qualitest-system/src/main/java/com/qualitest/api/util/HttpEgressAllowlist.java)
- 脚本：[ApiRequestScriptService.java](../../qualitest-system/src/main/java/com/qualitest/api/script/ApiRequestScriptService.java)、[useApiDebugScript.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useApiDebugScript.js)
- [useApiDebugPersist.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useApiDebugPersist.js)、[useApiDebugDraft.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useApiDebugDraft.js)
- 设置抽屉里的「API 调试发送」

**先跳过**

- [FlowHttpRequestBuilder.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/FlowHttpRequestBuilder.java)（堂 M；改「发出去长什么样」时再对一次）

**页面入口**：项目详情 → 接口 → 调试页签。

**主要 HTTP**

| 方法 | 路径 | 作用 |
|---|---|---|
| POST | `/test/http-wire` | 装箱 |
| POST | `/test/http-forward` | 服务端代发 |
| POST | `/test/api-request-script/pre` `/post` | 前后置脚本 |

## 主流程

1. 打开接口，工作台用 overlay 结果铺草稿。  
2. 托管头做成一行；同名手动头优先。  
3. `POST /test/http-wire` 拼 URL / 头 / 可序列化正文。form-data 文件仍由浏览器组。  
4. 前置脚本。  
5. 用素材列表替换 `{{asset.*}}`。  
6. 浏览器直连，或 Java 转发（出站白名单）。  
7. 后置脚本。  
8. 保存走 `PUT /project/testProjectApi`（堂 F 的 peel）。

转发服务**不再**按项目配置补托管头，调试台必须在发送前把最终 headers 写好。

## 交界

- **F**：详情 overlay、保存 peel  
- **H**：托管行计算  
- **J**：发送前拉素材  
- **U**：file 行上传  
- **M**：共享 [HttpWirePacker.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/HttpWirePacker.java) 与鉴权解析器；调用链不同

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 发出去的 URL / 头 / body | [HttpWirePacker.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/HttpWirePacker.java)；调试再看 [useApiDebugSend.js](../../qualitest-ui/apps/web/src/views/project/testProject/composables/useApiDebugSend.js) 入参 |
| 浏览器跨域失败 | transport 是否为 `browser`；无转发地址时会回落 browser |
| 托管头没带上 | [debugManagedAuthRow.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/debugManagedAuthRow.js) 与 `pickHeadersForSend`；不要去改 forward 补头 |
| 改发送方式不生效 | `debug_http_transport` 与前端 normalize |

## 减复杂度

- **留**：调试发送与跑流共用装箱和出站。  
  「URL、头、body 怎么装箱」是同一个问题，已经共用 Packer、Resolver、forward。再做第三套 HTTP 客户端，修 Content-Type 会只在一边好。

- **收**：占位符松紧、补头时机收成显式参数。  
  调试宽松替换，空着也能先发；跑流严格替换，缺变量就失败。这是真实差异，应收成参数，装箱仍走同一份 Builder。补头时机同理：调试在浏览器里先补，跑流在 Builder 里补，修托管头时容易只修一边。

- **收（先确认）**：评估 `browser` 与 Java 转发能否只留一条发送链。  
  浏览器直连和后端代发，曾经是为了 CORS 的两个问题。若产品已一律转发，两条发送链就是重复答案。收之前先确认还有没有人依赖直连。

- 总表见 [Y-simplify.md](./Y-simplify.md) §2.6、§2.7。

## 对照文档

- [debug-and-suite.md](../debug-and-suite.md)  
- [business-modules.md](../business-modules.md) §2.2 调试台 vs 跑流

## 自测

- [ ] 能走完装箱 → 替换占位符 → 发送  
- [ ] 知道转发不再补托管头  
- [ ] 知道装箱与跑流共享  
- [ ] 知道调试发送请求带 `testProjectId`，并验当前项目 `api:view`
