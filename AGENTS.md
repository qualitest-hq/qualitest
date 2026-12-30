# Agent 说明

本仓库面向人与各类 AI 助手的约定以 **`docs/`** 与根目录社区文件为准，**不依赖**提交 `.cursor/` 等编辑器私有配置。

## 写 / 改测试时

先阅读并遵循：**[docs/testing-conventions.md](./docs/testing-conventions.md)**  
（JUnit / Vitest；可读命名、AAA、断言对行为；生成代码必审。）

## 文档入口（分层）

| 用途 | 文档 |
|------|------|
| **产品总入口**（概念 / 鉴权 / 专文索引 / 数据结构 JSONC 地图） | [docs/project-summary.md](./docs/project-summary.md) |
| **修时代码**（模块 A→U、交界、必看路径、前后端同语义） | [docs/business-modules.md](./docs/business-modules.md) |
| **按模块走读代码**（打开哪些文件、按什么顺序读） | [docs/code-walk/00-index.md](./docs/code-walk/00-index.md) |
| 部署 / Compose / Flyway | [docs/deploy.md](./docs/deploy.md) |
| MCP 接入与权限场景 | [docs/mcp.md](./docs/mcp.md) · 工具 I/O 形状见 [docs/mcp-tool-io.md](./docs/mcp-tool-io.md) |
| 社区与安全 | [README.md](./README.md) · [CONTRIBUTING.md](./CONTRIBUTING.md) · [SECURITY.md](./SECURITY.md) · [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md) |

专文清单与形状权威统一看 **project-summary §7 / §8**，勿在本文再维护完整表。

回复与用户可见说明默认使用中文。
