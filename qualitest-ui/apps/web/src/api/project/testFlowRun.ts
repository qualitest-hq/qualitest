import axios from 'axios';

import { getToken } from '@/utils/auth';
import request from '@/utils/request';

export interface TriggerTestFlowRunParams {
  testFlowId: string;
  testProjectEnvId?: string;
  /** 本次运行从哪个入口节点进入；画布有多个入口时传入 */
  entryNodeId?: string;
  runScenarioId?: string;
  /** 触发来源短名：ui / mcp / suite / http / subflow */
  triggerType?: string;
  [key: string]: unknown;
}

/** 批量串行队列单条 */
export interface TriggerTestFlowRunBatchItemParams {
  testFlowId: string;
  /** 多场景入口时指定从哪个入口进入 */
  entryNodeId?: string;
  runScenarioId?: string;
}

/** 批量串行触发请求 */
export interface TriggerTestFlowRunBatchParams {
  items?: TriggerTestFlowRunBatchItemParams[];
  testFlowIds?: string[];
  testProjectEnvId?: string;
  triggerType?: string;
  stopOnNonPass?: boolean;
  perRunTimeoutMs?: number;
}

/** 批量串行单项结果 */
export interface TriggerTestFlowRunBatchItemResult {
  testFlowId?: string | number;
  runScenarioId?: string;
  runId?: string | number;
  status?: string;
  errorMessage?: string;
  durationMs?: number;
}

/** 批量串行汇总结果 */
export interface TriggerTestFlowRunBatchResult {
  items?: TriggerTestFlowRunBatchItemResult[];
  stoppedEarly?: boolean;
  passedCount?: number;
  failedCount?: number;
  pausedCount?: number;
  otherCount?: number;
  skippedCount?: number;
}

/** 后端 Run 头字段（列表项或详情 run 节点） */
export interface ApiTestFlowRun {
  testFlowRunId?: string | number;
  testFlowId?: string | number;
  testProjectEnvId?: string | number;
  runScenarioId?: string;
  status?: string;
  graphJsonSnapshot?: string;
  graphFingerprint?: string;
  flowSnapshot?: string;
  startedAt?: string;
  finishedAt?: string;
  durationMs?: string | number;
  errorCode?: string;
  errorMessage?: string;
  /** 触发来源短名：ui / mcp / suite / http / subflow */
  triggerType?: string;
  /** 本次 Run 入口种类（scenario / subflow / http / 协议短名） */
  entryKind?: string;
  /** 本次 Run 入口节点 id */
  entryNodeId?: string;
  /** 定稿出参（out）摘要 JSON 文本 */
  outSummary?: string;
  runExecutionState?: string;
  pausedAt?: string;
}

/** 快照栈单条 */
export interface SnapshotStackItem {
  nodeId?: string;
  snapshotId?: string;
}

/**
 * paused Run 详情中的暂停信息。
 * pauseReason=await_input 时带 hintText、fields，且 availableDecisions 只有 continueWithInput / abort；
 * 旧失败类暂停可能只带 abort。
 */
export interface RunPauseInfo {
  /** 暂停原因：await_input；旧记录还可能是 node_failure / snapshot_failure */
  pauseReason?: string;
  pauseNodeId?: string;
  currentNodeId?: string;
  snapshotStack?: SnapshotStackItem[];
  pausedAt?: string;
  /** 服务端允许的决策列表，前端只渲染这些按钮 */
  availableDecisions?: ResumeDecision[];
  /** 等待填表时给人看的提示文案；服务端从暂停节点 data.hintText 填入 */
  hintText?: string;
  /** 等待填表时的字段定义，用于渲染表单 */
  fields?: InputPauseField[];
}

/** 暂停面板上的单个输入项定义 */
export interface InputPauseField {
  /** 写入 flow 的变量名 */
  name: string;
  label?: string;
  /** text / textarea / password / number / boolean / select / multiselect / date / datetime */
  type?: string;
  required?: boolean;
  placeholder?: string;
  defaultValue?: unknown;
  options?: Array<{ label?: string; value?: string }>;
}

/**
 * 续跑决策取值。
 * continueWithInput：提交填表结果并完成 Input 节点；仅 await_input 可用。
 */
export type ResumeDecision =
  | 'restoreAndRetry'
  | 'retryInPlace'
  | 'skip'
  | 'abort'
  | 'continueWithInput';

/** POST resume 请求体 */
export interface ResumeTestFlowRunParams {
  decision: ResumeDecision;
  /** restoreAndRetry 时的快照 id */
  snapshotId?: string;
  /** continueWithInput 时提交的字段值：字段 name → 值 */
  inputs?: Record<string, unknown>;
}

export interface ResumeRunResult {
  testFlowRunId?: string | number;
  status?: string;
  idempotent?: boolean;
  errorCode?: string;
  errorMessage?: string;
}

/** 后端单步记录行 */
export interface ApiTestFlowRunStep {
  testFlowRunStepId?: string | number;
  stepIndex?: string | number;
  nodeId?: string;
  nodeType?: string;
  nodeName?: string;
  status?: string;
  durationMs?: string | number;
  edgeId?: string;
  stepDetails?: string;
}

/** GET /project/testFlowRun/{id} 响应体 */
export interface ApiTestFlowRunDetail {
  run?: ApiTestFlowRun;
  steps?: ApiTestFlowRunStep[];
  pauseInfo?: RunPauseInfo | null;
}

export interface TestFlowRunListParams {
  testFlowId?: string;
  pageNum?: number;
  pageSize?: number;
  [key: string]: unknown;
}

/**
 * 触发跑流回执。
 * started：已开跑，含 runId；
 * queued：已入环境排队，含 queueItemId，尚无 runId。
 */
export interface TriggerTestFlowRunOutcome {
  /** started | queued */
  state?: string;
  /** 已开跑时的 Run 主键 */
  runId?: string | number;
  /** 排队项 id，用于轮询开跑或取消排队 */
  queueItemId?: string;
  testProjectId?: string | number;
  testProjectEnvId?: string | number;
  /** 提示文案，如排队原因 */
  message?: string;
}

/**
 * 解析 trigger 接口 data。
 * 对象形态按 TriggerTestFlowRunOutcome 使用；
 * 若仍是裸 runId 字符串/数字，则视为已开跑（state=started）。
 */
export function parseTriggerOutcome(data: unknown): TriggerTestFlowRunOutcome {
  if (data && typeof data === 'object') {
    return data as TriggerTestFlowRunOutcome;
  }
  if (data != null && String(data).trim() !== '') {
    return { state: 'started', runId: data as string | number };
  }
  return {};
}

/**
 * 触发正式 Run。
 * 环境空闲或项目并行 → started；
 * 按环境串行且占用中 → queued。
 */
export function triggerTestFlowRun(data: TriggerTestFlowRunParams) {
  return request({
    url: '/project/testFlowRun/trigger',
    method: 'post',
    data,
  });
}

/**
 * 服务端串行批量触发（短批/脚本用）。
 * 长批请用客户端逐条 trigger + 轮询，以免 HTTP 超时。
 */
export function triggerTestFlowRunBatch(data: TriggerTestFlowRunBatchParams) {
  return request({
    url: '/project/testFlowRun/triggerBatch',
    method: 'post',
    data,
  });
}

/** 查询单次 Run 详情（执行中也可轮询，步骤随执行变长） */
export function getTestFlowRun(testFlowRunId: string | number) {
  return request({
    url: `/project/testFlowRun/${testFlowRunId}`,
    method: 'get',
  });
}

export function listTestFlowRun(query?: TestFlowRunListParams) {
  return request({
    url: '/project/testFlowRun/list',
    method: 'get',
    params: query,
  });
}

export function delTestFlowRun(testFlowRunIds: string | number) {
  return request({
    url: `/project/testFlowRun/${testFlowRunIds}`,
    method: 'delete',
  });
}

export function resumeTestFlowRun(
  testFlowRunId: string | number,
  data: ResumeTestFlowRunParams,
) {
  return request({
    url: `/project/testFlowRun/${testFlowRunId}/resume`,
    method: 'post',
    data,
  });
}

/** 下载单次运行的简易 HTML 报告；返回 blob 与服务端建议文件名 */
export async function downloadTestFlowRunHtmlReport(testFlowRunId: string | number): Promise<{
  blob: Blob;
  fileName: string;
}> {
  const baseURL = import.meta.env.VITE_APP_BASE_API;
  const res = await axios({
    method: 'get',
    url: `${baseURL}/project/testFlowRun/${testFlowRunId}/report.html`,
    responseType: 'blob',
    headers: { Authorization: 'Bearer ' + getToken() },
  });
  const headerName = res.headers?.['download-filename'];
  let fileName = `qualitest-run-${testFlowRunId}.html`;
  if (headerName) {
    try {
      fileName = decodeURIComponent(String(headerName));
    } catch {
      fileName = String(headerName);
    }
  }
  return { blob: res.data as Blob, fileName };
}
