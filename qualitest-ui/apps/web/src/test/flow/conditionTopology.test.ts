/**
 * 测谁：conditionTopology 分支真相 → 出边投影
 * 边界：连线写 target 后边表对齐；删 ELIF 后边与 branches 一致；属性路径禁止旁路漏边
 * 单跑：pnpm test conditionTopology
 */
import { beforeEach, describe, expect, it } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'
import {
  projectConditionOutEdges,
  removeConditionBranch,
  setConditionBranchTarget,
} from '@/views/project/testFlow/utils/conditionTopology'

describe('conditionTopology', () => {
  beforeEach(() => {
    setupFreshPinia()
  })

  function seedCondition() {
    const store = useFlowCanvasStore()
    store.nodes = [
      {
        id: 'c1',
        type: 'condition',
        position: { x: 0, y: 0 },
        data: {
          branches: [
            { id: 'if1', kind: 'if', conditions: [] },
            { id: 'elif1', kind: 'elif', conditions: [], target: 'n-old' },
            { id: 'else1', kind: 'else', conditions: [] },
          ],
        },
      },
      { id: 'n-a', type: 'http', position: { x: 200, y: 0 }, data: {} },
      { id: 'n-old', type: 'http', position: { x: 200, y: 80 }, data: {} },
      { id: 'n-b', type: 'delay', position: { x: 200, y: 160 }, data: {} },
    ]
    store.edges = [
      {
        id: 'e-stale',
        source: 'c1',
        target: 'n-old',
        type: 'condition',
        sourceHandle: 'out-elif1',
      },
      { id: 'e-other', source: 'n-a', target: 'n-b' },
    ]
    return store
  }

  it('setConditionBranchTarget 后投影边与 branches 对齐，并保留无关边', () => {
    const store = seedCondition()
    setConditionBranchTarget(store, 'c1', 'if1', 'n-a')
    const branches = store.nodes.find((n) => n.id === 'c1')!.data.branches as Array<{
      id: string
      target?: string
    }>
    expect(branches.find((b) => b.id === 'if1')?.target).toBe('n-a')
    expect(branches.find((b) => b.id === 'elif1')?.target).toBe('n-old')

    const outs = store.edges.filter((e) => e.source === 'c1')
    expect(outs).toHaveLength(2)
    expect(outs.some((e) => e.target === 'n-a' && e.sourceHandle === 'out-if1')).toBe(true)
    expect(outs.some((e) => e.target === 'n-old' && e.sourceHandle === 'out-elif1')).toBe(true)
    expect(store.edges.some((e) => e.id === 'e-other')).toBe(true)
  })

  it('removeConditionBranch 删 ELIF 后边表不再含该 target', () => {
    const store = seedCondition()
    const next = removeConditionBranch(store, 'c1', 'elif1')
    expect(next?.map((b) => b.id)).toEqual(['if1', 'else1'])
    expect(store.edges.filter((e) => e.source === 'c1')).toHaveLength(0)
    expect(store.edges.some((e) => e.id === 'e-other')).toBe(true)
  })

  it('projectConditionOutEdges 清掉无 branches 支撑的孤儿出边', () => {
    const store = seedCondition()
    const node = store.nodes.find((n) => n.id === 'c1')!
    node.data.branches = [
      { id: 'if1', kind: 'if', conditions: [] },
      { id: 'else1', kind: 'else', conditions: [] },
    ]
    projectConditionOutEdges(store, 'c1')
    expect(store.edges.filter((e) => e.source === 'c1')).toHaveLength(0)
  })
})
