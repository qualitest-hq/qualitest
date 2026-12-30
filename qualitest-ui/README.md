# qualitest-ui（质衡前端）

本目录为 **pnpm workspace 根**，包含浏览器端 Vue SPA（`apps/web`）与共享契约包（`packages/transport-types`）。被测 HTTP：浏览器经 Vite 代理与 axios（`ApiDebugTab`）；调试发送也可走 Java 服务端转发。

## 环境要求

- Node.js 22+（与 CI / pnpm 11 要求一致，建议 ≥ 22.13）
- pnpm 11.x（推荐 Corepack：`corepack enable`）
- 开发联调时需先启动质衡后端（默认 `http://localhost:8800`），与 `apps/web` 下 Vite 代理配置一致

## 安装依赖

在 **`qualitest-ui`** 根目录执行：

```bash
pnpm install
```

镜像源由本目录 `.npmrc` 统一配置（默认 npmmirror）；海外可改该文件或覆盖本地配置。

## 常用命令

均在 **`qualitest-ui`** 根目录执行。

| 命令 | 说明 |
|------|------|
| `pnpm dev` 或 `pnpm dev:web` | 启动 Web 开发服务（Vite，默认端口 **5180**，可用环境变量 `VITE_DEV_SERVER_PORT` 覆盖） |
| `pnpm build` 或 `pnpm build:web` | 生产构建 Web，产物目录 **`apps/web/dist`** |
| `pnpm build:stage` | 使用 staging 模式构建 Web |
| `pnpm preview` | 本地预览已构建的 Web 静态资源 |

## apps 与 packages

| 目录 | 语义 | 本仓内容 |
|------|------|----------|
| **`apps/`** | 可部署、可运行的应用 | `web`：Vue SPA |
| **`packages/`** | 被 apps 引用的共享库 | `transport-types`：错误码、媒体 MIME 等无 UI 契约 |

依赖方向：`apps/web` → `packages/*`。

## 目录说明

| 路径 | 说明 |
|------|------|
| `apps/web` | Vue 3 + Vite 单页应用，包名 `@qualitest/web` |
| `apps/web/src/transport` | HTTP 传输抽象（浏览器直连 / Java 转发） |
| `packages/transport-types` | 传输层契约，包名 `@qualitest/transport-types` |

## 环境变量（Web）

在 **`apps/web`** 下维护 `.env.development`、`.env.production`、`.env.staging` 等（Vite 从该目录读取）。

| 变量 | 说明 |
|------|------|
| `VITE_APP_BASE_API` | 治理类接口同源前缀（如 `/dev-api`），开发时由 Vite 代理到后端 |
| `VITE_DEV_SERVER_PORT` | 可选：本地开发服务器端口（默认 `5180`） |
| `VITE_QUALITEST_HTTP_TRANSPORT` | 可选：构建默认调试传输模式；**项目设置中的切换优先于此项** |
| `VITE_HTTP_FORWARD_API` | 与 `VITE_APP_BASE_API` 同源的 Java 转发路径，如 `/dev-api/test/http-forward`（对应后端 `POST /test/http-forward`，需登录 JWT 且请求体带当前 `testProjectId`、具备该项目 `api:view`；实现见 `qualitest-admin` `TestHttpForwardController`） |

| 模式 | 触发条件 | API 调试请求去向 | 备注 |
|------|----------|------------------|------|
| `browser` | 默认，未配置 `VITE_QUALITEST_HTTP_TRANSPORT` | 浏览器 axios 直连被测 URL | 受浏览器 CORS 限制 |
| `browser-java-forward` | 项目设置 →「服务端代理」，或 `VITE_QUALITEST_HTTP_TRANSPORT=browser-java-forward` | 先发到 `VITE_HTTP_FORWARD_API`，再由 Java 转发 | 需配置 `VITE_HTTP_FORWARD_API` 且质衡后端已启动 |

## 与后端仓库的关系

`qualitest-ui` 位于主仓根目录下（与 Maven 模块并列）；前端构建产物路径为 **`qualitest-ui/apps/web/dist`**；部署时将该目录作为静态资源由 Nginx 或网关托管即可。
