/**
 * 测谁：buildFlowGraphInput 序列化不写回 store.nodes
 * 边界：选中 scenario-entry + runConfig 有场景时，toGraphJson 叠到拷贝上
 * 单跑：pnpm test buildFlowGraphInput
 */
import { beforeEach, describe, expect, it } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { toGraphJson } from '@/views/project/testFlow/graphAdapter'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'
import { buildFlowGraphInput } from '@/views/project/testFlow/utils/buildFlowGraphInput'

describe('buildFlowGraphInput', () => {
  beforeEach(() => {
    setupFreshPinia()
  })

  it('序列化后不改 store.nodes 引用与入口 scenarios', () => {
    const store = useFlowCanvasStore()
    const entryScenarios = [
      { id: 's1', name: '入口内', envId: '1', inSeed: {}, remark: '' },
    ]
    store.nodes = [
      {
        id: 'e-sc',
        type: 'scenario-entry',
        position: { x: 0, y: 0 },
        data: { scenarios: entryScenarios },
      },
    ]
    store.selectedRunEntryNodeId = 'e-sc'
    store.runConfig = {
      activeScenarioId: 's2',
      scenarios: [{ id: 's2', name: '编辑中', envId: '2', inSeed: { k: 1 }, remark: '' }],
    }
    const nodesRef = store.nodes
    const entryRef = store.nodes[0]
    const scenariosRef = store.nodes[0].data?.scenarios

    const graph = toGraphJson(buildFlowGraphInput(store))

    expect(store.nodes).toBe(nodesRef)
    expect(store.nodes[0]).toBe(entryRef)
    expect(store.nodes[0].data?.scenarios).toBe(scenariosRef)
    expect((store.nodes[0].data?.scenarios as Array<{ id: string }>)[0].id).toBe('s1')
    expect(graph.nodes.find((n) => n.id === 'e-sc')?.data?.scenarios?.[0]?.id).toBe('s2')
  })
})
