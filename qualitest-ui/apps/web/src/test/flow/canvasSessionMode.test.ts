/**
 * 测谁：canvasSessionMode 会话互斥解析
 * 单跑：pnpm test canvasSessionMode
 */
import { describe, expect, it } from 'vitest'

import {
  isCanvasSessionExclusive,
  resolveCanvasSessionMode,
} from '@/views/project/testFlow/utils/canvasSessionMode'

describe('canvasSessionMode', () => {
  it('idle / 单会话模式', () => {
    expect(
      resolveCanvasSessionMode({
        simulateActive: false,
        replayActive: false,
        liveRunActive: false,
      }),
    ).toBe('idle')
    expect(
      resolveCanvasSessionMode({
        simulateActive: true,
        replayActive: false,
        liveRunActive: false,
      }),
    ).toBe('simulate')
    expect(
      resolveCanvasSessionMode({
        simulateActive: false,
        replayActive: true,
        liveRunActive: false,
      }),
    ).toBe('replay')
  })

  it('异常并存时 liveRun 优先', () => {
    expect(
      resolveCanvasSessionMode({
        simulateActive: true,
        replayActive: true,
        liveRunActive: true,
      }),
    ).toBe('liveRun')
  })

  it('互斥：至多一个 active', () => {
    expect(
      isCanvasSessionExclusive({
        simulateActive: true,
        replayActive: false,
        liveRunActive: false,
      }),
    ).toBe(true)
    expect(
      isCanvasSessionExclusive({
        simulateActive: true,
        replayActive: true,
        liveRunActive: false,
      }),
    ).toBe(false)
  })
})
