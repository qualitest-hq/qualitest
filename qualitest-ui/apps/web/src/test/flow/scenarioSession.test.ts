/**
 * 测谁：scenarioSession 入口选中与场景视图解析
 * 边界：当前选中入口读 runConfig；其它入口读落盘 data.scenarios；按 scenarioId 定位
 * 单跑：pnpm test scenarioSession
 */
import { beforeEach, describe, expect, it } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'
import {
  bindScenarioEntry,
  findScenarioEntryIdByScenarioId,
  formatScenarioEntrySummary,
  resolveScenariosForEntryView,
} from '@/views/project/testFlow/utils/scenarioSession'

describe('scenarioSession', () => {
  beforeEach(() => {
    setupFreshPinia()
  })

  function seedTwoEntries() {
    const store = useFlowCanvasStore()
    store.nodes = [
      {
        id: 'e-a',
        type: 'scenario-entry',
        position: { x: 0, y: 0 },
        data: {
          scenarios: [{ id: 'sa', name: 'A落盘', envId: '', inSeed: {}, remark: '' }],
        },
      },
      {
        id: 'e-b',
        type: 'scenario-entry',
        position: { x: 0, y: 80 },
        data: {
          scenarios: [{ id: 'sb', name: 'B落盘', envId: '', inSeed: {}, remark: '' }],
        },
      },
    ]
    return store
  }

  it('当前选中入口的视图场景跟 runConfig，摘要计数同步', () => {
    const store = seedTwoEntries()
    bindScenarioEntry(store, 'e-a')
    store.runConfig.scenarios.push({
      id: 'sa2',
      name: '新加未 flush',
      envId: '',
      inSeed: {},
      remark: '',
    })
    expect(resolveScenariosForEntryView(store, 'e-a')).toHaveLength(2)
    expect(formatScenarioEntrySummary(store, 'e-a')).toBe('2 个场景')
    // 未选中的入口仍读落盘
    expect(resolveScenariosForEntryView(store, 'e-b')).toHaveLength(1)
    expect(formatScenarioEntrySummary(store, 'e-b')).toBe('1 个场景')
  })

  it('findScenarioEntryIdByScenarioId 优先当前会话 runConfig', () => {
    const store = seedTwoEntries()
    bindScenarioEntry(store, 'e-a')
    store.runConfig.scenarios = [
      { id: 'only-session', name: '仅会话', envId: '', inSeed: {}, remark: '' },
    ]
    expect(findScenarioEntryIdByScenarioId(store, 'only-session')).toBe('e-a')
    expect(findScenarioEntryIdByScenarioId(store, 'sb')).toBe('e-b')
  })
})
