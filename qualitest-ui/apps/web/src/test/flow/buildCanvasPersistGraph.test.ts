/**
 * 覆盖 buildCanvasPersistGraph：
 * - 默认带 Staging persist 过滤，排除未确认的新增节点
 * - applyPersistFilter:false 输出实画布草稿
 * - 选中场景入口时把 runConfig.scenarios 叠到该入口，且不写回 store
 */
import { beforeEach, describe, expect, it } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { buildCanvasPersistGraph } from '@/views/project/testFlow/utils/buildCanvasPersistGraph'
import type { FlowDesignPatch } from '@/views/project/testFlow/types/aiDesignTypes'
import { useAiStagingStore } from '@/views/project/testFlow/stores/aiStagingStore'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'

describe('buildCanvasPersistGraph', () => {
  beforeEach(() => {
    setupFreshPinia()
  })

  it('默认 persist filter 排除 pending addNode', () => {
    const canvasStore = useFlowCanvasStore()
    const stagingStore = useAiStagingStore()
    const patch: FlowDesignPatch = {
      addNodes: [{ id: '9001', type: 'http', data: { name: '暂存' } }],
    }
    stagingStore.hydrateStagingFromPatch('msg-1', patch, {
      nodes: [],
      edges: [],
      runConfig: { activeScenarioId: 'sc1', scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {} }] },
    })
    canvasStore.nodes = [
      { id: '9001', type: 'http', position: { x: 0, y: 0 }, data: { name: '暂存' } },
    ]

    const filtered = buildCanvasPersistGraph()
    const live = buildCanvasPersistGraph({ applyPersistFilter: false })
    expect(filtered.nodes.some((n) => n.id === '9001')).toBe(false)
    expect(live.nodes.some((n) => n.id === '9001')).toBe(true)
  })

  it('选中 scenario-entry 时把 runConfig.scenarios 叠进落盘图', () => {
    const store = useFlowCanvasStore()
    store.nodes = [
      {
        id: 'e-sc',
        type: 'scenario-entry',
        position: { x: 0, y: 0 },
        data: {
          scenarios: [{ id: 's1', name: '入口内', envId: '1', inSeed: {}, remark: '' }],
        },
      },
    ]
    store.selectedRunEntryNodeId = 'e-sc'
    store.runConfig = {
      activeScenarioId: 's2',
      scenarios: [{ id: 's2', name: '编辑中', envId: '2', inSeed: { k: 1 }, remark: '' }],
    }

    const graph = buildCanvasPersistGraph({ applyPersistFilter: false })
    const entry = graph.nodes.find((n) => n.id === 'e-sc')
    expect(entry?.data?.scenarios?.[0]?.id).toBe('s2')
    // store 未被副作用改写
    expect((store.nodes[0].data?.scenarios as Array<{ id: string }>)[0].id).toBe('s1')
  })
})
