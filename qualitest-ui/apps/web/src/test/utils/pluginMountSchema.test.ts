/**
 * 测项目挂载卡片：读后端已解析的 projectMount，pattern 收成整串匹配。
 * 边界：无 projectMount / 无 fields 不出卡片；已有锚点不重复；含 | 的模式整串匹配。
 * 单跑：pnpm test pluginMountSchema（在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'

import {
  anchorPattern,
  buildMountCards,
  mountFieldsToSchema,
} from '@/views/project/testProject/utils/pluginMountSchema'

describe('pluginMountSchema', () => {
  it('anchorPattern 整串匹配', () => {
    // 前提：后端 Pattern.matches 整串匹配；期望：前端 pattern 同样只接受整串
    const re = (p: string) => new RegExp(anchorPattern(p))
    expect(re('[a-z]+').test('abc')).toBe(true)
    expect(re('[a-z]+').test('abc1')).toBe(false)
    expect(anchorPattern('^[a-z]+$')).toBe('^(?:[a-z]+)$')
    expect(re('a|b').test('ab')).toBe(false)
    expect(re('a|b').test('b')).toBe(true)
    expect(re('cost\\$').test('cost$')).toBe(true)
    expect(anchorPattern('')).toBe('')
  })

  it('mountFieldsToSchema 收必填与 pattern', () => {
    const schema = mountFieldsToSchema({
      fields: [{ name: 'bindAlias', required: true, pattern: '[a-z0-9-]+' }, { name: 'note' }],
    })
    expect(schema?.required).toEqual(['bindAlias'])
    expect(schema?.properties.bindAlias.pattern).toBe('^(?:[a-z0-9-]+)$')
    expect(schema?.properties.note.pattern).toBeUndefined()
    expect(mountFieldsToSchema({ fields: [] })).toBeNull()
  })

  it('buildMountCards 只读 pkg.projectMount，不解析 manifestJson', () => {
    const cards = buildMountCards([
      { pluginId: 'p.mount', displayName: '存档点', projectMount: { fields: [{ name: 'bindAlias', required: true }] } },
      { pluginId: 'p.none', manifestJson: '{"projectMount":{"fields":[{"name":"x"}]}}' },
    ])
    expect(cards.map((c) => c.pluginId)).toEqual(['p.mount'])
    expect(cards[0].displayName).toBe('存档点')
  })
})
