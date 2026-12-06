/**
 * 测谁：第 3 期 Staging 四层硬契约
 * - persist filter ≠ 实画布草稿
 * - confirm filter 排除其它 pending 场景
 * - 半自动永不自动保存
 * - 放弃 Staging 可干净回到基线
 * 单跑：pnpm test stagingBoundary.contract
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { buildCanvasPersistGraph } from '@/views/project/testFlow/composables/buildCanvasPersistGraph'
import {
  resetStagingConfirmGatesForTests,
  useAiStagingConfirm,
} from '@/views/project/testFlow/composables/useAiStagingConfirm'
import type { FlowDesignPatch } from '@/views/project/testFlow/types/aiDesignTypes'
import { useAiStagingStore } from '@/views/project/testFlow/stores/aiStagingStore'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'
import { clearAllStagingState, STAGING_CONFIRM_NEVER_AUTOSAVES } from '@/views/project/testFlow/utils/stagingLayers'

const requestConfirmMock = vi.fn()
const saveFlowMock = vi.fn(async () => true)

vi.mock('element-plus', () => ({
  ElMessage: { success: vi.fn(), warning: vi.fn(), info: vi.fn(), error: vi.fn() },
}))

vi.mock('@/views/project/testFlow/utils/computeBaseGraphHash', () => ({
  computeBaseGraphHash: vi.fn(async () => 'hash-contract'),
  shouldBlockConfirmByBaseGraphHash: vi.fn(() => false),
}))

vi.mock('@/views/project/testFlow/utils/confirmFlowDesignUnit', () => ({
  requestConfirmFlowDesignUnit: (...args: unknown[]) => requestConfirmMock(...args),
  CONFIRM_UNIT_TIMEOUT_MS: 30_000,
}))

vi.mock('@/views/project/testFlow/composables/useFlowGraph', () => ({
  useFlowGraph: () => ({ saveFlow: (...args: unknown[]) => saveFlowMock(...args) }),
}))

vi.mock('@/views/project/testFlow/composables/useFlowHistory', () => ({
  useFlowHistory: () => ({ pushHistory: vi.fn() }),
}))

vi.mock('@/views/project/testFlow/composables/useFlowViewport', () => ({
  useFlowViewport: () => ({
    waitForCanvasReady: vi.fn(async () => undefined),
    focusNodeIds: vi.fn(async () => true),
    waitForViewportSettled: vi.fn(async () => undefined),
  }),
}))

describe('stagingBoundary.contract', () => {
  beforeEach(() => {
    setupFreshPinia()
    resetStagingConfirmGatesForTests()
    requestConfirmMock.mockReset()
    saveFlowMock.mockReset()
    requestConfirmMock.mockResolvedValue({
      graphJson: {
        nodes: [{ id: 'n1', type: 'http', position: { x: 0, y: 0 }, data: {} }],
        edges: [],
        meta: {
          activeScenarioId: 'sc1',
          scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {} }],
        },
      },
      baseGraphHash: 'hash-contract',
    })
  })

  it('契约常量：半自动 confirm 永不自动保存', () => {
    expect(STAGING_CONFIRM_NEVER_AUTOSAVES).toBe(true)
  })

  it('persist filter 排除 pending 场景；实画布草稿另册保留', () => {
    const canvas = useFlowCanvasStore()
    const staging = useAiStagingStore()
    canvas.nodes = [
      {
        id: 'e1',
        type: 'scenario-entry',
        position: { x: 0, y: 0 },
        data: { scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {}, remark: '' }] },
      },
    ]
    canvas.selectedRunEntryNodeId = 'e1'
    canvas.runConfig = {
      activeScenarioId: 'sc1',
      scenarios: [
        { id: 'sc1', name: '默认', envId: '', inSeed: {}, remark: '' },
        { id: 'sc-pending', name: '暂存场景', envId: '', inSeed: {}, remark: '' },
      ],
    }
    staging.hydrateStagingFromPatch(
      'msg-1',
      {
        scenarioPatch: {
          addScenarios: [{ id: 'sc-pending', name: '暂存场景', envId: '', inSeed: {} }],
        },
      },
      {
        nodes: canvas.nodes,
        edges: [],
        runConfig: {
          activeScenarioId: 'sc1',
          scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {}, remark: '' }],
        },
      },
    )

    const filter = staging.buildPersistFilter()
    expect(filter.scenarioFilter?.excludeScenarioIds.has('sc-pending')).toBe(true)

    const persist = buildCanvasPersistGraph()
    const live = buildCanvasPersistGraph({ applyPersistFilter: false })
    const persistScenarios = persist.nodes.find((n) => n.id === 'e1')?.data?.scenarios as Array<{ id: string }>
    const liveScenarios = live.nodes.find((n) => n.id === 'e1')?.data?.scenarios as Array<{ id: string }>
    expect(persistScenarios?.some((s) => s.id === 'sc-pending')).toBe(false)
    expect(liveScenarios?.some((s) => s.id === 'sc-pending')).toBe(true)
  })

  it('buildConfirmPersistFilter 确认 A 时排除其它 pending 场景 B', () => {
    const staging = useAiStagingStore()
    staging.hydrateStagingFromPatch(
      'msg-1',
      {
        scenarioPatch: {
          addScenarios: [
            { id: 'sa', name: 'A', envId: '', inSeed: {} },
            { id: 'sb', name: 'B', envId: '', inSeed: {} },
          ],
        },
      },
      {
        nodes: [],
        edges: [],
        runConfig: { activeScenarioId: 'sc1', scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {} }] },
      },
    )
    const filter = staging.buildConfirmPersistFilter('addScenario:sa')
    expect(filter.scenarioFilter?.excludeScenarioIds.has('sa')).toBe(false)
    expect(filter.scenarioFilter?.excludeScenarioIds.has('sb')).toBe(true)
  })

  it('confirmUnit 成功后不调用 saveFlow', async () => {
    const canvas = useFlowCanvasStore()
    const staging = useAiStagingStore()
    canvas.testProjectId = '10'
    canvas.runConfig = {
      activeScenarioId: 'sc1',
      scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {}, remark: '' }],
    }
    staging.hydrateStagingFromPatch(
      'msg-1',
      { addNodes: [{ id: '9001', type: 'http', data: { name: 'A' } }] },
      { nodes: [], edges: [], runConfig: canvas.runConfig },
    )
    expect(staging.getUnit('addNode:9001')?.status).toBe('pending')

    const { confirmUnit } = useAiStagingConfirm()
    await confirmUnit('addNode:9001')

    expect(staging.getUnit('addNode:9001')?.status).toBe('confirmed')
    expect(saveFlowMock).not.toHaveBeenCalled()
    expect(STAGING_CONFIRM_NEVER_AUTOSAVES).toBe(true)
  })

  it('clearAllStagingState 后 pending 归零且可再 hydrate', () => {
    const staging = useAiStagingStore()
    staging.hydrateStagingFromPatch(
      'msg-1',
      { addNodes: [{ id: '9001', type: 'http', data: { name: 'x' } }] },
      {
        nodes: [],
        edges: [],
        runConfig: { activeScenarioId: 'sc1', scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {} }] },
      },
    )
    expect(staging.pendingCount).toBeGreaterThan(0)
    clearAllStagingState()
    expect(staging.pendingCount).toBe(0)
    expect(Object.keys(staging.unitsById)).toHaveLength(0)
  })
})
