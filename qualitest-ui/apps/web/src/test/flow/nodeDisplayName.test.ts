import { describe, expect, it } from 'vitest'

import {
  isDefaultNodeName,
  resolveNodeDisplayName,
} from '@/views/project/testFlow/utils/nodeDisplayName'
import { nodeTypeLabel } from '@/utils/flow/nodeTypes'

describe('nodeDisplayName', () => {
  it('旧英文默认名视为未起名', () => {
    expect(isDefaultNodeName('assert', 'Assert')).toBe(true)
    expect(isDefaultNodeName('delay', 'Delay')).toBe(true)
    expect(isDefaultNodeName('http', 'HTTP')).toBe(true)
    expect(isDefaultNodeName('assert', nodeTypeLabel('assert'))).toBe(true)
  })

  it('自定义名保留', () => {
    expect(isDefaultNodeName('assert', '校验登录码')).toBe(false)
    expect(resolveNodeDisplayName('assert', '校验登录码')).toEqual({
      title: '校验登录码',
      typeLabel: '断言',
    })
  })

  it('旧英文名展示回落中文类型', () => {
    expect(resolveNodeDisplayName('assign', 'Assign')).toEqual({
      title: '赋值',
      typeLabel: '赋值',
    })
    expect(resolveNodeDisplayName('input', '')).toEqual({
      title: '等待输入',
      typeLabel: '等待输入',
    })
  })
})
