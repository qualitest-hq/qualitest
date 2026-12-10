import { describe, expect, it } from 'vitest'

import {
  isDefaultNodeName,
  resolveNodeDisplayName,
} from '@/views/project/testFlow/utils/nodeDisplayName'
import { nodeTypeLabel } from '@/utils/flow/nodeTypes'

describe('nodeDisplayName', () => {
  it('仅当前中文类型 label 视为未起名', () => {
    // 前提：name 等于当前类型中文 label，或为空
    // 期望：算默认名；英文旧写法不算默认名
    expect(isDefaultNodeName('assert', nodeTypeLabel('assert'))).toBe(true)
    expect(isDefaultNodeName('assert', '')).toBe(true)
    expect(isDefaultNodeName('assert', 'Assert')).toBe(false)
    expect(isDefaultNodeName('http', 'HTTP')).toBe(false)
  })

  it('自定义名保留', () => {
    // 前提：用户自定义中文名
    // 期望：标题原样，类型 label 仍为断言
    expect(isDefaultNodeName('assert', '校验登录码')).toBe(false)
    expect(resolveNodeDisplayName('assert', '校验登录码')).toEqual({
      title: '校验登录码',
      typeLabel: '断言',
    })
  })

  it('空名回落中文类型；英文名按自定义展示', () => {
    // 前提：空 name，或历史英文名
    // 期望：空 → 中文类型；英文 → 原样当自定义标题
    expect(resolveNodeDisplayName('input', '')).toEqual({
      title: '等待输入',
      typeLabel: '等待输入',
    })
    expect(resolveNodeDisplayName('assign', 'Assign')).toEqual({
      title: 'Assign',
      typeLabel: '赋值',
    })
  })
})
