/**
 * 测横幅占位符替换：已知 token 替换、未知 {{…}} 换成破折号；按横幅所属插件读值。
 * 边界：空文案、无 values 时仍清掉未知占位符；不含占位符不发请求；同插件只读一次；读失败为「—」。
 * 单跑：pnpm test bannerPlaceholders（在 qualitest-ui 或 apps/web 下）
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'

const invokeEnvPlugin = vi.fn()
vi.mock('@/api/project/pluginHost', () => ({
  invokeEnvPlugin: (...args: unknown[]) => invokeEnvPlugin(...args),
}))

import { applyBannerPlaceholders, resolvePluginBanners } from '@/utils/plugin/bannerPlaceholders'

describe('bannerPlaceholders', () => {
  beforeEach(() => {
    invokeEnvPlugin.mockReset()
  })

  it('用已知 token 替换 clock.now，未知占位符变为破折号', () => {
    expect(
      applyBannerPlaceholders('系统时间 {{clock.now}}', {
        '{{clock.now}}': '2026-12-06T10:00:00+08:00',
      }),
    ).toBe('系统时间 2026-12-06T10:00:00+08:00')
    expect(applyBannerPlaceholders('状态 {{foo.bar}}', {})).toBe('状态 —')
  })

  it('空文案与无 values 时安全', () => {
    expect(applyBannerPlaceholders('', {})).toBe('')
    expect(applyBannerPlaceholders(null, {})).toBe('')
    expect(applyBannerPlaceholders('{{clock.now}}', undefined)).toBe('—')
  })

  it('按 banner.pluginId 读 clock.read，同插件只读一次', async () => {
    // 前提：同一插件两条含占位符横幅 + 一条无占位符横幅；期望：只对该插件调一次
    invokeEnvPlugin.mockResolvedValue({ data: { now: '2026-12-07T08:00:00+08:00' } })
    const out = await resolvePluginBanners(9, [
      { pluginId: 'p.clock', text: '时间 {{clock.now}}' },
      { pluginId: 'p.clock', text: '再显示 {{clock.now}}' },
      { pluginId: 'p.other', text: '静态' },
    ])
    expect(invokeEnvPlugin).toHaveBeenCalledTimes(1)
    expect(invokeEnvPlugin).toHaveBeenCalledWith(9, { pluginId: 'p.clock', capability: 'clock.read', args: {} })
    expect(out.map((b) => b.text)).toEqual([
      '时间 2026-12-07T08:00:00+08:00',
      '再显示 2026-12-07T08:00:00+08:00',
      '静态',
    ])
  })

  it('读失败替换为破折号', async () => {
    invokeEnvPlugin.mockRejectedValue(new Error('down'))
    const out = await resolvePluginBanners(9, [{ pluginId: 'p.clock', text: '时间 {{clock.now}}' }])
    expect(out[0].text).toBe('时间 —')
  })
})
