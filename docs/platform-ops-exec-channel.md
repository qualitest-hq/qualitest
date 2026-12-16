# 执行通道

> **一句话**：质衡怎么「够到」被测机上的业务 CLI（`sdap` / `sdss` / `qt-sut-sys-clock-dial` 等）。  
> **状态**：**已落地** `local-exec`、`exec-agent`；通道由平台**推断**。  
> **总览**：[platform-plugins.md](./platform-plugins.md) · **执行代理专文**：[design.md](https://github.com/qualitest-hq/qualitest-plugin-sut-exec-agent/blob/main/docs/design.md)  
> **协议 JSONC**：本文 §3 为通道权威；插件仓 design 说明书 + 指针，勿另起第二套协议正文。

---

## 1. 先分清两件事

| | 是什么 | 例子 |
| --- | --- | --- |
| **载荷** | 被测机上真正干活的命令（说明书 `runtime.cli.bin`） | `sdap archive.create` |
| **通道** | 质衡 Invoker **如何**起这条命令 | 本机直起进程，或 HTTP 经执行代理代跑 |

通道是**核心**调度能力，不是业务插件里的作者字段。  
「被测执行代理」是**官方插件**（`qualitest.sut-exec-agent`）：分机时代跑别人的 CLI，并承接 Web 推送装包/写 bind。

```text
同机（最常见）：
  被测机安装业务 CLI → 环境启用业务插件 → local-exec → 跑流

分机（HTTP）：
  被测机：执行代理进程 + 业务 CLI
  质衡：启用 qualitest.sut-exec-agent，config 填 baseUrl（须可达）
  跑流 → Invoker → exec-agent → 业务 CLI

分机（SSH）：
  后置未实现（不占作者配置表）
```

| | 核心通道 | 执行代理插件 |
| --- | --- | --- |
| 干什么 | Invoker 解析 `local-exec` / `exec-agent` | 被测旁代跑服务 + 徽章 |
| 同机要不要 | 默认 `local-exec` | **不必启用** |
| 算插件吗 | 否 | **是**（`providesExecChannel: true`） |

---

## 2. 通道推断

> **人话**：平台看环境里有没有**已启用**且说明书带 `providesExecChannel: true` 的插件，并且它的 `config` 里 `baseUrl` 非空。

| 推断结果 | 条件 |
| --- | --- |
| **`local-exec`** | 无通道提供者，或 `baseUrl` 为空 |
| **`exec-agent`** | 存在已启用的 `providesExecChannel` 插件且 `baseUrl` 可达；启用该通道插件时须 `ping` 成功 |

**执行代理环境 config**（作者只关心通道插件这一行，不写 `channel.*`）：

| 字段 | 规则 |
| --- | --- |
| `baseUrl` | **必填**（启用时）；执行代理 HTTP 根地址 |
| `token` | 可选；鉴权用，**禁止**写进流程图 |

**业务插件**：说明书只声明 `runtime.cli`（`bin` / `pingArgs` / 可选 `argMap`）。跑流时 Invoker 对**当前能力所属插件**取 `cli.bin`，再按上表选通道执行同一条 CLI。

用 `exec-agent` 时：除业务插件已启用外，环境里还须启用执行代理且 `baseUrl` 能通；否则 Invoke 失败（`CLI_UNREACHABLE` 等）。

---

## 3. 执行代理协议（HTTP）

前提：被测旁**已经在跑**执行代理（Compose 边车或人工首装）。  
质衡 Web **自己写不进**被测盘；有代理后可经 Host `sut-push` 让代理写盘。

### `ping`

```jsonc
{ "ok": true, "version": "0.1.0", "hostname": "sut-demo-01" }
```

### `exec`（代跑业务 CLI）

```jsonc
// 请求
{
  "bin": "sdap",
  "args": ["archive.create", "--config", "CONFIG_PATH"],
  "configText": "{ ... }",
  "timeoutMs": 120000
}
// 响应
{
  "ok": true,
  "exitCode": 0,
  "stdout": "{ \"ok\": true, ... }",
  "stderrTail": "...",
  "durationMs": 842
}
```

规则：`bin` 须为合法产品 id，且只起该产品约定安装目录 `{opt}/bin/{bin}`（不回退 PATH）；禁止 `bash -c` 拼串；超时杀进程组；内网 + token。插件作者**不必**在说明书登记代理名单。

### `install`（推送装业务 CLI）

```jsonc
// POST …/install
{
  "productId": "sdap",
  "version": "0.1.0",
  "artifactUrl": "http://qualitest:8800/project/pluginHost/artifact/<token>",
  "sha256": "<hex>"
}
// 响应
{ "ok": true, "productId": "sdap", "binPath": "/usr/local/lib/sdap/bin/sdap" }
```

`productId` 默认取业务说明书 `runtime.cli.bin`（`push.products[]` 可显式覆盖）。代理拉制品、校验哈希、落到该产品约定目录（默认公式与插件 install 脚本对齐，可用 `{PREFIX}_OPT` 等覆盖）。非法产品 id 或哈希不符 → 失败。

### `bind-write`（只写绑定文件）

```jsonc
// POST …/bind-write
{
  "productId": "sdap",
  "bindAlias": "demo-mall",
  "body": { "bindAlias": "demo-mall", "projectId": "12", "targets": { } }
}
// 响应
{ "ok": true, "path": "/etc/sdap/bind/demo-mall.json" }
```

只允许写 `{etc}/bind/{bindAlias}.json`，禁止任意路径。鉴权同 `exec`（Bearer）。

### `uninstall`（卸载业务 CLI）

```jsonc
// POST …/uninstall
{ "productId": "sdap" }
// 响应
{ "ok": true, "productId": "sdap", "binPath": "/usr/local/lib/sdap/bin/sdap", "removed": true }
```

按合法产品 id 删除 `opt/bin` 下二进制；文件不存在视为成功。宿主卸包勾选环境时调用。

Host API（需项目权限）：

- `POST /project/pluginHost/env/{envId}/sut-push/install`
- `POST /project/pluginHost/env/{envId}/sut-push/bind`
- 卸包勾选 CLI：`POST /project/pluginHost/uninstall`（体含 `uninstallCliEnvIds`）

制品由 Host 用短时 token 暴露本机已落盘的二进制。

---

## 4. 落地对照

- [x] 同机：不启用执行代理，业务 CLI + `local-exec` 可跑通（存档点主路径）
- [x] 环境可启用「执行代理」插件行
- [ ] 分机：`exec-agent` 转发一次业务 `ping` / `archive.create`
- [ ] 非法 `bin` 拒绝；合法 id 只从约定产品目录起进程
- [ ] 经 `/install` + `/bind-write` 后业务可通；坏 token / 非法 product 明确失败
- [ ] `ssh` 通道（后置）