/**
 * 测调色板可用性键、步骤匹配、argsSchema、可用状态与摘要。
 * 边界：只认 pluginId::paletteNodeId，不按 capability 回退；投影未拉到为中性；
 * 已拉到但键为空 = 确实无可用步骤；缺 paletteNodeId 视为不可用。
 * 单跑：pnpm test paletteUi（在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'

import {
  AVAILABILITY_UNKNOWN,
  availabilityFromKeys,
  availabilityKey,
  findPaletteNode,
  isPluginActionUnavailable,
  isUsableArgsSchema,
  keysFromPaletteNodes,
  pluginActionStatus,
  pluginActionSummary,
  pluginPaletteToNodeOverride,
  resolveArgsSchema,
} from '@/utils/plugin/paletteUi'

const CLOCK = 'qualitest.sut-sys-clock-dial'

describe('paletteUi', () => {
  const nodes = [
    {
      pluginId: CLOCK,
      id: 'clock-advance',
      capability: 'clock.advance',
      argsSchema: { type: 'object', properties: { by: { type: 'string' } } },
    },
    {
      pluginId: CLOCK,
      id: 'clock-read',
      capability: 'clock.read',
      argsSchema: { properties: {} },
    },
  ]

  it('availabilityKey / keysFromPaletteNodes 只生成步骤 id 键', () => {
    // 前提：两项调色板步骤；期望：只出 pluginId::id，不出 capability 键
    expect(availabilityKey('a', 'b')).toBe('a::b')
    expect(availabilityKey('', 'b')).toBe('')
    expect(keysFromPaletteNodes(nodes)).toEqual([`${CLOCK}::clock-advance`, `${CLOCK}::clock-read`])
  })

  it('pluginPaletteToNodeOverride 预填 name 与三元组并清空 config', () => {
    expect(pluginPaletteToNodeOverride({
      pluginId: CLOCK,
      id: 'clock-advance',
      label: '快进被测系统时间',
      capability: 'clock.advance',
    })).toEqual({
      name: '快进被测系统时间',
      pluginId: CLOCK,
      paletteNodeId: 'clock-advance',
      capability: 'clock.advance',
      config: {},
    })
  })

  it('findPaletteNode 只按 paletteNodeId 匹配', () => {
    // 前提：只给 capability 不给 paletteNodeId；期望：匹配不到
    expect(findPaletteNode(nodes, { pluginId: CLOCK, paletteNodeId: 'clock-advance' })?.capability)
      .toBe('clock.advance')
    expect(findPaletteNode(nodes, { pluginId: CLOCK, capability: 'clock.read' } as never)).toBeNull()
    expect(findPaletteNode(nodes, { pluginId: 'other', paletteNodeId: 'clock-read' })).toBeNull()
  })

  it('resolveArgsSchema：有 type 或非空 properties 才返回，否则为无参数步骤', () => {
    expect(resolveArgsSchema(nodes, { pluginId: CLOCK, paletteNodeId: 'clock-advance' })?.properties?.by)
      .toEqual({ type: 'string' })
    expect(resolveArgsSchema(nodes, { pluginId: CLOCK, paletteNodeId: 'clock-read' })).toBeNull()
    expect(isUsableArgsSchema({ properties: {} })).toBe(false)
    expect(isUsableArgsSchema({ type: 'string' })).toBe(true)
    expect(isUsableArgsSchema({ description: 'x' })).toBe(false)
  })

  it('pluginActionStatus：未拉到 / 未配置为中性', () => {
    const data = { pluginId: CLOCK, paletteNodeId: 'clock-advance' }
    expect(pluginActionStatus(AVAILABILITY_UNKNOWN, data)).toBe('unknown')
    expect(pluginActionStatus(undefined, data)).toBe('unknown')
    expect(pluginActionStatus(availabilityFromKeys([]), { pluginId: '' })).toBe('unknown')
  })

  it('pluginActionStatus：已拉到后按键判定，空集合也判不可用', () => {
    const avail = availabilityFromKeys(keysFromPaletteNodes(nodes))
    expect(pluginActionStatus(avail, { pluginId: CLOCK, paletteNodeId: 'clock-advance' })).toBe('ok')
    expect(pluginActionStatus(avail, { pluginId: CLOCK, paletteNodeId: 'clock-reset' })).toBe('unavailable')
    // 缺 paletteNodeId：即使 capability 对得上也不可用
    expect(pluginActionStatus(avail, { pluginId: CLOCK, capability: 'clock.advance' })).toBe('unavailable')
    expect(isPluginActionUnavailable(availabilityFromKeys([]), { pluginId: CLOCK, paletteNodeId: 'clock-advance' }))
      .toBe(true)
  })

  it('pluginActionSummary：能力名优先，缺省退回步骤 id', () => {
    expect(pluginActionSummary({ pluginId: CLOCK, capability: 'clock.read', paletteNodeId: 'clock-read' }))
      .toBe(`${CLOCK} · clock.read`)
    expect(pluginActionSummary({ pluginId: CLOCK, paletteNodeId: 'clock-read' })).toBe(`${CLOCK} · clock-read`)
    expect(pluginActionSummary({ pluginId: CLOCK })).toBe(CLOCK)
    expect(pluginActionSummary({})).toBe('')
  })
})
