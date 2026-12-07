/**
 * 测环境插件 UI 投影单份缓存与 hasEnabledHook。
 * 边界：同环境命中缓存只发一次请求；force 重拉；refresh 重拉并让 version 自增；
 * 请求失败不留缓存；hasEnabledHook 要求已启用且宿主兼容。
 * 单跑：pnpm test pluginEnvUi（在 qualitest-ui 或 apps/web 下）
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'

const getEnvPluginUi = vi.fn()
vi.mock('@/api/project/pluginHost', () => ({
  getEnvPluginUi: (...args: unknown[]) => getEnvPluginUi(...args),
}))

import {
  hasEnabledHook,
  loadPluginEnvUi,
  refreshPluginEnvUi,
  usePluginEnvUi,
} from '@/utils/plugin/pluginEnvUi'

describe('pluginEnvUi', () => {
  beforeEach(() => {
    getEnvPluginUi.mockReset()
  })

  it('同环境命中缓存，force 重拉', async () => {
    // 前提：环境 101 首拉成功；期望：再拉不发请求，force 再发一次
    getEnvPluginUi.mockResolvedValue({ data: { env: [{ pluginId: 'p' }] } })
    const a = await loadPluginEnvUi(101)
    const b = await loadPluginEnvUi('101')
    expect(getEnvPluginUi).toHaveBeenCalledTimes(1)
    expect(a).toBe(b)
    expect(a.badges).toEqual([])
    await loadPluginEnvUi(101, { force: true })
    expect(getEnvPluginUi).toHaveBeenCalledTimes(2)
  })

  it('refresh 重拉写缓存并让 version 自增，订阅方再取命中新缓存', async () => {
    // 前提：已有旧缓存；期望：refresh 发一次请求，之后 load 不再请求且拿到新数据
    getEnvPluginUi
      .mockResolvedValueOnce({ data: { env: [{ pluginId: 'old' }] } })
      .mockResolvedValueOnce({ data: { env: [{ pluginId: 'new' }] } })
    const { version } = usePluginEnvUi()
    await loadPluginEnvUi(202)
    const before = version.value
    await refreshPluginEnvUi(202)
    expect(version.value).toBe(before + 1)
    const after = await loadPluginEnvUi(202)
    expect(after.env[0].pluginId).toBe('new')
    expect(getEnvPluginUi).toHaveBeenCalledTimes(2)
  })

  it('请求失败不留缓存', async () => {
    getEnvPluginUi.mockRejectedValueOnce(new Error('boom')).mockResolvedValueOnce({ data: {} })
    await expect(loadPluginEnvUi(303)).rejects.toThrow('boom')
    await loadPluginEnvUi(303)
    expect(getEnvPluginUi).toHaveBeenCalledTimes(2)
  })

  it('无环境 id 不发请求', async () => {
    const res = await loadPluginEnvUi('')
    expect(res.env).toEqual([])
    expect(getEnvPluginUi).not.toHaveBeenCalled()
  })

  it('hasEnabledHook 要求已启用且宿主兼容', () => {
    const hooks = [{ name: 'onCheckpoint' }]
    expect(hasEnabledHook([{ enabled: true, hooks }], 'onCheckpoint')).toBe(true)
    expect(hasEnabledHook([{ enabled: false, hooks }], 'onCheckpoint')).toBe(false)
    expect(hasEnabledHook([{ enabled: true, hostCompatible: false, hooks }], 'onCheckpoint')).toBe(false)
    expect(hasEnabledHook([{ enabled: true, hooks }], 'onRunPrepare')).toBe(false)
    expect(hasEnabledHook(null as never, 'onCheckpoint')).toBe(false)
  })
})
