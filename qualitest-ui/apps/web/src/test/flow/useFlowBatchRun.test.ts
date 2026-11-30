/**
 * 测 useFlowBatchRun：套件启动后轮询详情并刷新进度。
 * 边界：mock 套件 API；不启后端、不落库、不真实轮询。
 * 单跑：pnpm test useFlowBatchRun   （在 qualitest-ui 或 apps/web 下）
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/project/testSuiteRun', () => ({
  startTestSuiteRun: vi.fn(),
  getTestSuiteRun: vi.fn(),
  abortTestSuiteRun: vi.fn(),
}))

import { getTestSuiteRun, startTestSuiteRun } from '@/api/project/testSuiteRun'
import { useFlowBatchRun } from '@/views/project/testFlow/composables/useFlowBatchRun'

const mockedStartSuiteRun = vi.mocked(startTestSuiteRun)
const mockedGetSuiteRun = vi.mocked(getTestSuiteRun)

describe('useFlowBatchRun', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  it('套件启动后轮询详情并收敛进度', async () => {
    // 前提：start 返回 pending 项；轮询详情返回 passed 项且头状态离开 running
    // 期望：进度刷新为 passed，轮询到终态即停止
    mockedStartSuiteRun.mockResolvedValue({
      data: {
        testSuiteRunId: 'sr1',
        status: 'running',
        items: [
          {
            testSuiteRunItemId: 'item1',
            testFlowId: 'f1',
            flowNameSnapshot: '退款主链',
            entryNodeId: 'e1',
            runScenarioId: 'sc1',
            scenarioNameSnapshot: '冒烟',
            status: 'pending',
          },
        ],
      },
    } as any)
    mockedGetSuiteRun.mockResolvedValue({
      data: {
        testSuiteRunId: 'sr1',
        status: 'passed',
        items: [
          {
            testSuiteRunItemId: 'item1',
            testFlowId: 'f1',
            flowNameSnapshot: '退款主链',
            entryNodeId: 'e1',
            runScenarioId: 'sc1',
            scenarioNameSnapshot: '冒烟',
            status: 'passed',
            durationMs: 12,
          },
        ],
      },
    } as any)

    const batch = useFlowBatchRun()
    await batch.start({ testProjectId: 'p1', testSuiteId: 's1' })

    expect(mockedStartSuiteRun).toHaveBeenCalledTimes(1)
    expect(mockedGetSuiteRun).toHaveBeenCalledWith('sr1')
    expect(batch.progress.items[0]?.status).toBe('passed')
    expect(batch.progress.items[0]?.durationMs).toBe(12)
  })
})
