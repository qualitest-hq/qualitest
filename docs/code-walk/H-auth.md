# H · 项目鉴权

> 课表第 11 堂。Profile、接口/节点 `auth.mode`、运行期补托管头。鉴权挂项目，不挂环境。

## 过完应能回答

1. 多端 Profile 存在哪一列？里面有没有接口清单？  
2. `none` / `inherit` / `override` 分别在何时生效？  
3. 调试台和跑流补头是否共用同一个解析器？

## 拥有的事实

权威列：**`test_project.auth_profiles`**。Profile 含 `id` / `name` / `match.pathPrefix` / `headerName` / `headerValueTemplate` / `responseConvention`。预制 `apis[]` 只用于建项种子，运行期不当第二本花名册。

三层：

1. 项目 Profile：决定托管头模板。未命中 pathPrefix 则不加托管头。禁止单独 `/`。指定 `authProfileId` 优先，否则最长前缀。  
2. 接口或节点 `requestValue.auth`：本次 `none` / `inherit` / `override`。  
3. 运行期 [AuthHeaderResolver.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/AuthHeaderResolver.java)：算出真正发出的头。设计期不把托管头写入节点。

跑流鉴权只读**节点**上的 `requestValue.auth`；缺 mode 会在开跑门禁拦住。调试读的是**接口**行上的 auth，详情里算出 `managedAuthHeader`。

凭证占位通常是 `{{asset.*}}`，登录流 extract 写入素材库（堂 J）。

设置页保存 Profile 走整表替换语义；模板 Apply 按端名跳过已有项。AI 写入走 `MERGE_BY_ID`。

## 走读路径

**必读**

1. [AuthHeaderResolver.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/AuthHeaderResolver.java)
2. [ManagedAuthHeaderApplier.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/ManagedAuthHeaderApplier.java)
3. [ProjectAuthConfigSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/ProjectAuthConfigSupport.java)
4. [ProjectAuthConfig.java](../../qualitest-system/src/main/java/com/qualitest/api/model/ProjectAuthConfig.java)
5. [ApiAuthConfig.java](../../qualitest-system/src/main/java/com/qualitest/api/model/ApiAuthConfig.java)
6. [ApiAuthConfigSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/ApiAuthConfigSupport.java)
7. [ManagedAuthHeaderSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/ManagedAuthHeaderSupport.java)
8. [AuthProfileLibraryMergeSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/support/AuthProfileLibraryMergeSupport.java)
9. [ProjectSettingDrawer.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ProjectSettingDrawer.vue)
10. [projectAuthProfiles.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/projectAuthProfiles.js)
11. [ApiDesignTab.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/ApiDesignTab.vue)

**扫一眼**

- [AuthHeaderHintSupport.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/AuthHeaderHintSupport.java)、跑流 `FlowHttpRequestBuilder.mergeHeaders`（先托管头，再节点 headers 覆盖）
- [debugManagedAuthRow.js](../../qualitest-ui/apps/web/src/views/project/testProject/utils/debugManagedAuthRow.js)、[nodeAuthScope.ts](../../qualitest-ui/apps/web/src/views/project/testFlow/utils/nodeAuthScope.ts)
- 前端按 path 匹配 Profile：`matchProfileIdByPath`，应对上 `resolveProfileIdByPrefixOnly`
- AI 确认：`authProfileProposal/confirm`（堂 Q）

**先跳过**

- 平台登录 [auth.js](../../qualitest-ui/apps/web/src/utils/auth.js)、系统角色页

**页面入口**

- 设置抽屉「多端鉴权」  
- 接口设计页 auth mode  
- 调试台 Headers 顶部托管行  

Profile 的读写挂在 C 的 `GET/PUT /project/testProject`。接口 auth 挂在 `PUT /project/testProjectApi`。

## 主流程

1. 设置页拉项目，把 `authProfiles` 铺成多端表单。  
2. 改前缀 / 托管头 / 响应约定，保存只更新 `auth_profiles`。  
3. 设计页改某接口 `requestValue.auth.mode`。  
4. 打开调试：算出托管头行，发送前放进 wire。  
5. 跑流：[AuthHeaderResolver.java](../../qualitest-system/src/main/java/com/qualitest/project/auth/AuthHeaderResolver.java) 严格替换模板占位符后写入请求头。

`none` 只看本次 mode，不看路径是否命中 Profile。

## 交界

- **C**：同表读写入口  
- **I**：Apply 写入本列；模板上的 `credential` 捷径不落项目列  
- **F / T**：接口 auth 与调试展示  
- **J**：头模板引用素材  
- **G**：导入必带 mode  
- **M**：跑流补头

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 选端规则 | 最长 pathPrefix；禁止 `/` |
| 跑流少了头 | 节点 `requestValue.auth`，再看 Resolver |
| 设置页与 Apply 结果不同 | 两套合并策略本来就不同 |
| 新 Profile 字段 | [ProjectAuthConfig.java](../../qualitest-system/src/main/java/com/qualitest/api/model/ProjectAuthConfig.java)、normalize、设置页、模板 schema |

## 减复杂度

- **留**：Profile / mode / 运行期补头三层。  
  Profile 是项目运行时用哪套头模板；mode 是这一次请求跟不跟项目；Resolver 算出真正发出去的头。合成一份后，调试改一次 mode 会改掉项目默认，运行期补头会写回设计稿。

- **收**：设置页、Apply、AI 三种合并策略集中在同一 Support。  
  策略不同是因为意图不同：设置页整表替换，Apply 同名跳过，AI 按 id 合并。入口自己拼 `auth_profiles`，最长 pathPrefix、禁止 `/` 这些规则会只在设置页生效。前端按 path 选端必须与后端同一规则。

- 总表见 [Y-simplify.md](./Y-simplify.md) §1.1、§2.5。

## 对照文档

- [project-summary.md](../project-summary.md) §5  
- [business-modules.md](../business-modules.md) §2.1 鉴权分层

## 自测

- [ ] 能分开 Profile、mode、运行期补头  
- [ ] 知道 Profile 不含接口清单  
- [ ] 知道调试与跑流共用 Resolver，调用点不同
