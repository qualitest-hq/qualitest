# O · 开放 HTTP 入站

> 课表第 16 堂。`/open-http/{projectId}/**` 按图内 `http-entry` 触发执行。平台登录不拦这组路径。

## 过完应能回答

1. 路由登记在哪？有没有独立路由表？  
2. 两个流抢同一 method+path 时，保存和真正入站各怎样？  
3. 入站 Run 走不走环境串行槽？

## 拥有的事实

无路由表。权威是各流 `graph_json` 里 type=`http-entry` 的节点：`method`、`path`、`envId`、`fallbackOut`。

进程内索引 [OpenHttpRouteIndex.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRouteIndex.java)：`method + path` → 流与入口。图提交后失效。同 key 多方占用则索引剔除该键，入站 404；画布/列表仍能看到冲突双方。

`scenario-entry` / `subflow-entry` 不登记为开放 HTTP 路由。

运行事实仍落 `test_flow_run` / `test_flow_run_step`，`trigger_type=http`。入站名额由 [InboundSlotRegistry.java](../../qualitest-system/src/main/java/com/qualitest/flow/delivery/InboundSlotRegistry.java) 管理，与环境串行槽分开。

[SecurityConfig.java](../../qualitest-framework/src/main/java/com/qualitest/framework/config/SecurityConfig.java) 对 `/open-http/**` permitAll。业务鉴权做在图内节点。项目列 `open_http_allow_external` 控制是否允许外联。

Input 节点在入站路径上因不允许暂停而失败。

## 走读路径

**必读**

1. [OpenHttpIngressController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/openhttp/OpenHttpIngressController.java)
2. [OpenHttpIngressService.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpIngressService.java)
3. [OpenHttpRouteRegistry.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRouteRegistry.java)
4. [OpenHttpRouteIndex.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRouteIndex.java)
5. [OpenHttpRouteCatalog.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRouteCatalog.java)
6. [OpenHttpRoute.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRoute.java)
7. [OpenHttpRouteCollisionGate.java](../../qualitest-system/src/main/java/com/qualitest/flow/validate/OpenHttpRouteCollisionGate.java)
8. [EntryNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/EntryNodeHandler.java)
9. [ReturnNodeHandler.java](../../qualitest-system/src/main/java/com/qualitest/flow/node/impl/ReturnNodeHandler.java)
10. [RunDelivery.java](../../qualitest-system/src/main/java/com/qualitest/flow/delivery/RunDelivery.java)

**扫一眼**

- [InboundSlotRegistry.java](../../qualitest-system/src/main/java/com/qualitest/flow/delivery/InboundSlotRegistry.java)、[SettleSupport.java](../../qualitest-system/src/main/java/com/qualitest/flow/delivery/SettleSupport.java)、[DeferredResultDeliverySink.java](../../qualitest-system/src/main/java/com/qualitest/flow/delivery/DeferredResultDeliverySink.java)
- [FlowExternalPermission.java](../../qualitest-system/src/main/java/com/qualitest/flow/http/FlowExternalPermission.java)
- `POST /project/testFlow/validate?stage=ingress`
- 前端 `http-entry` 属性、[entryDoc.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/utils/entryDoc.ts)
- 流列表上的 `routeConflict`

**先跳过**

- 协议入口插件实现
- 碰撞单测

**页面入口**：没有独立入站管理页。在画布配置 `http-entry`；流列表可看到路由冲突。预检：`GET /project/testFlow/openHttpRoutes`。

## 主流程

1. 匿名请求打到 `/open-http/{projectId}/业务path`。  
2. 用 method+path 查索引；未登记或冲突 → 404。  
3. 若入口声明了 `inputShape`，不符 → 400，不跑图。  
4. `stage=ingress` 未就绪 → 400。  
5. 占入站名额；满则 503。  
6. 写 Run，从该 `http-entry` 起步；query/headers/body 进入 `ctx.in`。  
7. 走到 `http-return` 时写出 HTTP 响应并腾出名额（图可以继续跑）。  
8. 收束写终态。未交付则平台错误包。握连接超时只断开写出端。

保存图时就会解析路由并在冲突时打标；保存本身不因冲突而拒绝。

## 交界

- **L**：路由来自已保存图  
- **M**：同一套 Runner / Handler / 步骤落库；入站不走 `triggerRun` 的环境排队  
- **C**：`open_http_allow_external`  
- **E**：入口上的 `envId`  
- **N**：入站 Run 可出现在运行中心最近列表

## 维护时先查

| 改动 | 先打开 |
|---|---|
| path 规范化 | 只改 [OpenHttpRouteCatalog.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRouteCatalog.java) |
| 冲突仍能打进来 | 索引是否在冲突键上剔除；保存事件是否失效索引 |
| 503 越来越多 | 失败路径有没有 `release` 名额 |
| 想给入站加登录 | 产品口径是图内鉴权，不要在 Controller 加 JWT |

## 减复杂度

- **留**：路由权威在图内 `http-entry`，不另建路由表。  
  入站 path 是图的一部分。再加一张路由表，保存图时必须双写，漏一次就会打到旧图或 404。内存索引是缓存，权威仍是图。

- **留**：入站名额与环境槽分开。  
  环境槽防止同一 `baseUrl` 并行改被测数据；入站名额防止外部请求打满进程。共用一把锁，健康检查会堵住套件，或套件排队时入站全部 503。

- **收**：path 规范化只留 [OpenHttpRouteCatalog.java](../../qualitest-system/src/main/java/com/qualitest/flow/openhttp/OpenHttpRouteCatalog.java)；交付与释放名额不要散落多处。  
  两处规范化规则漂了，保存认为不冲突、入站却对不上。某条失败路径忘记 `release`，503 会越来越多。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.8。

## 对照文档

- [flow-contract-2.0.md](../flow-contract-2.0.md)  
- [test-flow-nodes.md](../test-flow-nodes.md)（入口 / 返回）

## 自测

- [ ] 能从 URL 跟到 `http-entry`  
- [ ] 知道冲突保存放行、入站 404  
- [ ] 知道入站名额与环境槽不是一把锁
