/**
 * 测调色板可用性键、贡献匹配、argsSchema 与不可用判定。
 * 边界：空列表、缺字段、keys 未拉到时不误报不可用。
 * 单跑：pnpm test paletteUi（在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'

import {
  availabilityKey,
  findPaletteContribution,
  isPluginActionUnavailable,
  isUsableArgsSchema,
  keysFromPaletteNodes,
  pluginPaletteToNodeOverride,
  resolveArgsSchema,
} from '@/utils/plugin/paletteUi'

describe('paletteUi', () => {
  const nodes = [
    {
      pluginId: 'qualitest.sut-sys-clock-dial',
      id: 'clock-advance',
      capability: 'clock.advance',
      argsSchema: {
        type: 'object',
        properties: { by: { type: 'string' } },
      },
    },
    {
      pluginId: 'qualitest.sut-sys-clock-dial',
      id: 'clock-read',
      capability: 'clock.read',
      argsSchema: { type: 'object', properties: {} },
    },
  ]

  it('availabilityKey / keysFromPaletteNodes 生成去重键', () => {
    expect(availabilityKey('a', 'b')).toBe('a::b')
    expect(availabilityKey('', 'b')).toBe('')
    expect(keysFromPaletteNodes(nodes)).toEqual([
      'qualitest.sut-sys-clock-dial::clock-advance',
      'qualitest.sut-sys-clock-dial::clock.advance',
      'qualitest.sut-sys-clock-dial::clock-read',
      'qualitest.sut-sys-clock-dial::clock.read',
    ])
  })

  it('pluginPaletteToNodeOverride 预填 name 与三元组', () => {
    // 前提：调色板项带 label/pluginId/id/capability；期望：落成节点 override
    expect(pluginPaletteToNodeOverride({
      pluginId: 'qualitest.sut-sys-clock-dial',
      id: 'clock-advance',
      label: '快进被测系统时间',
      capability: 'clock.advance',
    })).toEqual({
      name: '快进被测系统时间',
      pluginId: 'qualitest.sut-sys-clock-dial',
      contributionId: 'clock-advance',
      capability: 'clock.advance',
      config: {},
    })
  })

  it('findPaletteContribution 优先 contributionId，其次 capability', () => {
    expect(
      findPaletteContribution(nodes, {
        pluginId: 'qualitest.sut-sys-clock-dial',
        contributionId: 'clock-advance',
      })?.capability,
    ).toBe('clock.advance')
    expect(
      findPaletteContribution(nodes, {
        pluginId: 'qualitest.sut-sys-clock-dial',
        capability: 'clock.read',
      })?.id,
    ).toBe('clock-read')
    expect(findPaletteContribution(nodes, { pluginId: 'other' })).toBeNull()
  })

  it('resolveArgsSchema 仅在有可用 properties 或 type 时返回 schema', () => {
    expect(
      resolveArgsSchema(nodes, {
        pluginId: 'qualitest.sut-sys-clock-dial',
        contributionId: 'clock-advance',
      })?.properties?.by,
    ).toEqual({ type: 'string' })
    // properties 为空对象但声明了 type：仍可用
    expect(
      resolveArgsSchema(nodes, {
        pluginId: 'qualitest.sut-sys-clock-dial',
        contributionId: 'clock-read',
      })?.type,
    ).toBe('object')
    expect(isUsableArgsSchema({ properties: {} })).toBe(false)
    expect(isUsableArgsSchema({ type: 'string' })).toBe(true)
  })

  it('isPluginActionUnavailable：空 keys / 未填 pluginId 不误报', () => {
    expect(isPluginActionUnavailable([], { pluginId: 'a', capability: 'x' })).toBe(false)
    expect(isPluginActionUnavailable(['a::x'], { pluginId: '', capability: 'x' })).toBe(false)
    expect(
      isPluginActionUnavailable(['qualitest.sut-sys-clock-dial::clock.advance'], {
        pluginId: 'qualitest.sut-sys-clock-dial',
        capability: 'clock.advance',
      }),
    ).toBe(false)
    expect(
      isPluginActionUnavailable(['qualitest.sut-sys-clock-dial::clock.advance'], {
        pluginId: 'qualitest.sut-sys-clock-dial',
        capability: 'clock.reset',
      }),
    ).toBe(true)
  })
})
