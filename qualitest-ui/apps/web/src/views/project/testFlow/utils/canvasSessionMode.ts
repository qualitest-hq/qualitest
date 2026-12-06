/**
 * 画布会话模式互斥（第 4 期）。
 *
 * simulate / replay / liveRun 三选一；进入任一模式前须结束其它非兼容会话。
 * 正式 liveRun 优先于回放与路径模拟。
 */

export type CanvasSessionMode = 'idle' | 'simulate' | 'replay' | 'liveRun';

export type CanvasSessionFlags = {
  simulateActive: boolean;
  replayActive: boolean;
  liveRunActive: boolean;
};

/** 由三套会话旗标解析当前模式；若异常并存，liveRun > replay > simulate */
export function resolveCanvasSessionMode(flags: CanvasSessionFlags): CanvasSessionMode {
  if (flags.liveRunActive) return 'liveRun';
  if (flags.replayActive) return 'replay';
  if (flags.simulateActive) return 'simulate';
  return 'idle';
}

/** 是否允许多套会话同时为 active（契约：否） */
export function isCanvasSessionExclusive(flags: CanvasSessionFlags): boolean {
  const n =
    Number(!!flags.simulateActive) + Number(!!flags.replayActive) + Number(!!flags.liveRunActive);
  return n <= 1;
}
