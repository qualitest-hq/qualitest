/**
 * 测谁：canvasHighlightOverlay 高亮优先级
 * 边界：run 存在时压制 AI / 外部同步
 * 单跑：pnpm test canvasHighlightOverlay
 */
import { describe, expect, it } from 'vitest'

import {
  CANVAS_HIGHLIGHT_PRIORITY,
  resolveCanvasHighlightFlags,
} from '@/views/project/testFlow/utils/canvasHighlightOverlay'

describe('canvasHighlightOverlay', () => {
  it('优先级表 run > externalSync > aiConfirm', () => {
    expect(CANVAS_HIGHLIGHT_PRIORITY).toEqual(['run', 'externalSync', 'aiConfirm'])
  })

  it('回放当前步压制 AI 高亮', () => {
    const flags = resolveCanvasHighlightFlags({
      nodeId: 'n1',
      runHighlightNodeId: 'n1',
      runVisitedNodeIds: { n1: 'passed' },
      aiHighlightNodeIds: ['n1'],
      externalSyncHighlightNodeIds: ['n1'],
    })
    expect(flags.primary).toBe('run')
    expect(flags.isRunning).toBe(true)
    expect(flags.isAiHighlight).toBe(false)
    expect(flags.isExternalSyncHighlight).toBe(false)
  })

  it('仅有 AI 高亮时 primary=aiConfirm', () => {
    const flags = resolveCanvasHighlightFlags({
      nodeId: 'n2',
      runHighlightNodeId: null,
      runVisitedNodeIds: {},
      aiHighlightNodeIds: ['n2'],
      externalSyncHighlightNodeIds: [],
    })
    expect(flags.primary).toBe('aiConfirm')
    expect(flags.isAiHighlight).toBe(true)
  })

  it('外部同步优先于 AI', () => {
    const flags = resolveCanvasHighlightFlags({
      nodeId: 'n3',
      runHighlightNodeId: null,
      runVisitedNodeIds: {},
      aiHighlightNodeIds: ['n3'],
      externalSyncHighlightNodeIds: ['n3'],
    })
    expect(flags.primary).toBe('externalSync')
    expect(flags.isExternalSyncHighlight).toBe(true)
    expect(flags.isAiHighlight).toBe(false)
  })
})
