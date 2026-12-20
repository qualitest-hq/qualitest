// @vitest-environment jsdom
/**
 * 测环境页平台插件区的 CLI 版本对照界面。
 * 边界：卡片显示包版本；有 CLI 的插件才显示检查按钮；不一致时显示升级引导；
 * 推送安装成功后重新检查；点击刷新清除检查结果。
 * 单跑：pnpm test pluginEnvSectionCliVersion（在 qualitest-ui 或 apps/web 下）
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, nextTick } from 'vue'
import ElementPlus from 'element-plus'

const getEnvPluginUi = vi.fn()
const checkPluginCliVersion = vi.fn()
const sutPushInstall = vi.fn()

vi.mock('@/api/project/pluginHost', () => ({
  getEnvPluginUi: (...args: unknown[]) => getEnvPluginUi(...args),
  checkPluginCliVersion: (...args: unknown[]) => checkPluginCliVersion(...args),
  sutPushInstall: (...args: unknown[]) => sutPushInstall(...args),
  disableEnvPlugin: vi.fn(),
  enableEnvPlugin: vi.fn(),
  invokeEnvPlugin: vi.fn(),
  pingSutPushAgent: vi.fn(),
  sutPushBind: vi.fn(),
}))

vi.mock('@/utils/permission', () => ({
  checkPermi: () => true,
}))

import PluginEnvSection from '@/views/project/testProject/components/PluginEnvSection.vue'

const rows = [
  {
    pluginId: 'qualitest.sut-db-archive-point',
    displayName: '被测库存档点',
    version: '0.1.0',
    enabled: true,
    hostCompatible: true,
    hasCli: true,
    providesExecChannel: false,
    pushProducts: [{ productId: 'sdap' }],
    capabilities: [],
    configJson: '{}',
  },
  {
    pluginId: 'qualitest.sut-exec-agent',
    displayName: '被测执行代理',
    version: '0.1.0',
    enabled: true,
    hostCompatible: true,
    hasCli: true,
    providesExecChannel: true,
    pushProducts: [],
    capabilities: [],
    configJson: '{}',
  },
  {
    pluginId: 'qualitest.ui-only',
    displayName: '仅界面插件',
    version: '1.0.0',
    enabled: false,
    hostCompatible: true,
    hasCli: false,
    providesExecChannel: false,
    pushProducts: [],
    capabilities: [],
  },
]

let host: HTMLElement
let app: ReturnType<typeof createApp> | null = null

/** 连续冲刷微任务和视图更新，等待检查请求和按钮点击后的界面落定。 */
async function flush() {
  for (let i = 0; i < 6; i++) {
    await Promise.resolve()
    await nextTick()
  }
}

/** 取出当前页面上的插件卡片。 */
function cards() {
  return Array.from(host.querySelectorAll('.plugin-env-card')) as HTMLElement[]
}

/** 在指定区域内按按钮文字查找按钮。 */
function buttonByText(root: ParentNode, text: string) {
  return Array.from(root.querySelectorAll('button')).find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined
}

/** 挂载环境页插件区，并等待列表加载完成。 */
async function mountSection() {
  host = document.createElement('div')
  document.body.appendChild(host)
  app = createApp(PluginEnvSection, { envId: '9101', allowDestructiveReset: 1 })
  app.use(ElementPlus)
  app.config.globalProperties.$modal = { msgSuccess: vi.fn(), msgWarning: vi.fn() }
  app.mount(host)
  await flush()
}

describe('PluginEnvSection CLI 版本对照', () => {
  beforeEach(() => {
    getEnvPluginUi.mockReset()
    checkPluginCliVersion.mockReset()
    sutPushInstall.mockReset()
    getEnvPluginUi.mockResolvedValue({ data: { env: rows } })
  })

  afterEach(() => {
    app?.unmount()
    app = null
    host?.remove()
  })

  it('卡片显示包版本，只有声明 CLI 的插件显示检查按钮', async () => {
    // 前提：列表含两个有 CLI 的插件和一个仅界面插件；期望：每张卡片显示包版本，仅界面插件没有检查按钮
    await mountSection()
    const list = cards()
    expect(list).toHaveLength(3)
    expect(list[0].textContent).toContain('包版本 0.1.0')
    expect(list[2].textContent).toContain('包版本 1.0.0')
    expect(buttonByText(list[0], '检查 CLI 版本')).toBeTruthy()
    expect(buttonByText(list[1], '检查 CLI 版本')).toBeTruthy()
    expect(buttonByText(list[2], '检查 CLI 版本')).toBeUndefined()
    expect(checkPluginCliVersion).not.toHaveBeenCalled()
  })

  it('版本不一致时显示两个版本和推送安装引导，执行代理显示人工升级引导', async () => {
    // 前提：存档点检查返回不一致且可推送，执行代理检查返回不一致且只能人工升级
    // 期望：两张卡片分别显示对应引导
    checkPluginCliVersion.mockImplementation((_envId: string, pluginId: string) => Promise.resolve({
      code: 200,
      data: pluginId === 'qualitest.sut-exec-agent'
        ? { pluginId, packageVersion: '0.1.0', cliVersion: '0.2.0', status: 'MISMATCH', upgradeMode: 'MANUAL', pushProductIds: [] }
        : { pluginId, packageVersion: '0.1.0', cliVersion: '0.0.9', status: 'MISMATCH', upgradeMode: 'PUSH', pushProductIds: ['sdap'] },
    }))
    await mountSection()
    const list = cards()
    buttonByText(list[0], '检查 CLI 版本')!.click()
    buttonByText(list[1], '检查 CLI 版本')!.click()
    await flush()

    const sdap = list[0].querySelector('.plugin-env-card__version-result')?.textContent || ''
    expect(sdap).toContain('CLI 版本与包版本不一致')
    expect(sdap).toContain('包版本 0.1.0')
    expect(sdap).toContain('CLI 版本 0.0.9')
    expect(sdap).toContain('请点击本卡片的「推送安装 sdap」')

    const agent = list[1].querySelector('.plugin-env-card__version-result')?.textContent || ''
    expect(agent).toContain('CLI 版本 0.2.0')
    expect(agent).toContain('Compose 边车')
  })

  it('推送安装成功后重新检查版本，刷新后清除检查结果', async () => {
    // 前提：首次检查不一致，推送安装成功后再次检查一致
    // 期望：推送后显示一致；点击区块刷新后检查结果消失
    checkPluginCliVersion
      .mockResolvedValueOnce({
        code: 200,
        data: { packageVersion: '0.1.0', cliVersion: '0.0.9', status: 'MISMATCH', upgradeMode: 'PUSH', pushProductIds: ['sdap'] },
      })
      .mockResolvedValueOnce({
        code: 200,
        data: { packageVersion: '0.1.0', cliVersion: '0.1.0', status: 'MATCH', upgradeMode: 'PUSH', pushProductIds: ['sdap'] },
      })
    sutPushInstall.mockResolvedValue({ code: 200, data: { ok: true } })
    await mountSection()
    const card = cards()[0]
    buttonByText(card, '检查 CLI 版本')!.click()
    await flush()
    expect(card.textContent).toContain('CLI 版本与包版本不一致')

    buttonByText(card, '推送安装 sdap')!.click()
    await flush()
    expect(sutPushInstall).toHaveBeenCalledTimes(1)
    expect(checkPluginCliVersion).toHaveBeenCalledTimes(2)
    const after = card.querySelector('.plugin-env-card__version-result')?.textContent || ''
    expect(after).toContain('CLI 版本与包版本一致')
    expect(after).not.toContain('不一致')

    buttonByText(host, '刷新')!.click()
    await flush()
    expect(host.querySelectorAll('.plugin-env-card__version-result')).toHaveLength(0)
  })
})
