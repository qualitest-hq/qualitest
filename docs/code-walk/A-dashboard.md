# A · 首页仪表盘

> 课表第 21 堂。登录后首页的汇总、趋势、最近项目与 Run、待关注接口健康。无独立业务表。

## 过完应能回答

1. 首页数字从哪些表读？会不会用项目行上的 `api_count` 缓存当唯一来源？  
2. 非超管为什么只能看到自己参与的项目？  
3. 「待关注」依据流上的哪类字段？

## 拥有的事实

无仪表盘表。聚合读取：`test_project`、`test_project_member`、`test_flow`、`test_project_api`、`test_flow_run`。

接口数以实时 `COUNT` 为准。流上的 `api_health_warning_count > 0` 进入待关注列表。

Controller 没有 `@PreAuthorize`，登录即可调用；数据范围在 Service 里按成员过滤。超管不过滤。

## 走读路径

**必读**

1. [DashboardController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/dashboard/DashboardController.java)
2. [DashboardServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/dashboard/service/impl/DashboardServiceImpl.java)
3. [DashboardMapper.java](../../qualitest-system/src/main/java/com/qualitest/dashboard/mapper/DashboardMapper.java)
4. [DashboardMapper.xml](../../qualitest-system/src/main/resources/mapper/dashboard/DashboardMapper.xml)
5. [index/index.vue](../../qualitest-ui/apps/web/src/views/index/index.vue)
6. [dashboard.ts](../../qualitest-ui/apps/web/src/api/dashboard.ts)

**扫一眼**

- [views/index/components/](../../qualitest-ui/apps/web/src/views/index/components)：欢迎条、统计卡、趋势、快捷入口、最近项目、最近 Run、健康关注
- [IDashboardService.java](../../qualitest-system/src/main/java/com/qualitest/dashboard/service/IDashboardService.java) 与 result 类型

**先跳过**

- 流健康检查器怎么算出 `api_health_*`（堂 L / F）；本堂只消费已落库的列

**页面入口**：路由 `/index`。快捷入口进测试项目列表。

**主要 HTTP**（前缀 `/dashboard`）

| 方法 | 路径 | 作用 |
|---|---|---|
| GET | `/summary` | 计数、近几日通过率与趋势、最近项目与 Run |
| GET | `/apiHealthAttention` | 待关注流，含总数与最多 20 条 |

## 主流程

1. 登录进入 `/index`。  
2. 并行请求 summary 与 attention。  
3. 非超管带上 `memberUserId`。  
4. Mapper 用成员 EXISTS 过滤项目。  
5. 页面填卡片和列表。  
6. 关注项链到对应项目或流。

通过率窗口是近几日已结束 Run（passed / failed / cancelled）。改窗口或口径时，summary 里的趋势查询要一起看。

## 交界

- **C / D**：成员范围  
- **F / L**：接口计数与流健康列  
- **M**：Run 状态与趋势

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 看到别人的项目 | 每条 SQL 是否都带了成员过滤 |
| 接口数和详情不一致 | 是否误用了 `test_project.api_count` 缓存 |
| 待关注是空的 | 流表 `api_health_warning_count` 是否被回写 |

## 减复杂度

- **留**：无独立业务表，只聚合。  
  首页数字来自项目、接口、流、运行这些已有表。再给仪表盘建缓存表，就要在每次写业务时回写首页，漏一次数字就不一致。

- **收**：接口数口径收成一种。  
  汇总卡片走实时 `COUNT`；最近项目列表仍读 `test_project.api_count` 缓存。导入或删接口时若漏了回写缓存，首页卡片和汇总会对不上。成员过滤也只留查询里这一套，漏一条 SQL 就会看到别人的项目。

- 总表见 [Y-simplify.md](./Y-simplify.md)。

## 对照文档

- [business-modules.md](../business-modules.md) §A

## 自测

- [ ] 知道仪表盘不拥有业务表  
- [ ] 知道过滤发生在查询而不是菜单权  
- [ ] 知道待关注读的是流上已回写的健康计数
