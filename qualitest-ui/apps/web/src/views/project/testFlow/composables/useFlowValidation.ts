/**
 * 画布实时校验汇总（页面级单例）。
 *
 * 合并：服务端 stage=canvas issues（图结构/鉴权/API 语义/插件 platform 检查，已定级）与本地落盘地板。
 * 业务规则以服务端为准；本地只做即时地板。
 * 平移/缩放视口不触发服务端校验；Staging 有未确认边时 deferTopology。
 */
import { computed, ref, watch, type ComputedRef, type Ref } from 'vue'

import { validateTestFlowGraph, type FlowIssueRecord } from '@/api/project/testFlow'
import { validateGraphJson } from '@/utils/flow/graphValidate'

import { useAiStagingStore } from '../stores/aiStagingStore'
import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import {
  collectIssueNodeIds,
  issuesFromGraphValidation,
  resolveNodeIdsFromMessage,
  type FlowCanvasValidationIssue,
} from '../utils/flowValidationIssues'
import { stripViewportForCompare } from '../utils/reconcileFlowDirty'
import { graphJsonToSnapshotString } from '../utils/graphFingerprint'
import { hasPendingStagingEdgeUnits } from '../utils/stagingUnitIds'
import { buildCanvasPersistGraph } from '../utils/buildCanvasPersistGraph'

interface FlowValidationApi {
  issues: ComputedRef<FlowCanvasValidationIssue[]>
  /** 生效 ERROR 涉及的节点（红描边） */
  errorNodeIds: ComputedRef<Set<string>>
  /** 生效 WARNING 涉及的节点（琥珀描边）；同节点有 ERROR 时仍以 ERROR 为准 */
  warningNodeIds: ComputedRef<Set<string>>
  /** 生效 ERROR 条数（跑钮 / toast 只认此项） */
  errorCount: ComputedRef<number>
  serverIssues: Ref<FlowIssueRecord[]>
}

let singleton: FlowValidationApi | null = null

function trimId(raw: unknown): string {
  return raw != null ? String(raw).trim() : ''
}

function dedupeCanvasIssues(list: FlowCanvasValidationIssue[]): FlowCanvasValidationIssue[] {
  const seen = new Set<string>()
  const out: FlowCanvasValidationIssue[] = []
  for (const issue of list) {
    const key = `${issue.level}|${issue.code || ''}|${issue.message}|${(issue.nodeIds || []).join(',')}`
    if (seen.has(key)) continue
    seen.add(key)
    out.push(issue)
  }
  return out
}

function mapServerIssue(
  issue: FlowIssueRecord,
  graph: ReturnType<typeof buildCanvasPersistGraph>,
): FlowCanvasValidationIssue | null {
  const sev = String(issue?.severity || 'ERROR').toUpperCase()
  if (sev !== 'ERROR' && sev !== 'WARNING') return null
  const code = issue?.code != null && String(issue.code).trim() ? String(issue.code).trim() : undefined
  return {
    level: sev === 'WARNING' ? 'warning' : 'error',
    message: String(issue?.message || issue?.code || '').trim() || '校验失败',
    nodeIds: issue?.nodeId
      ? [String(issue.nodeId)]
      : resolveNodeIdsFromMessage(String(issue?.message || ''), graph),
    code,
  }
}

function createFlowValidation(): FlowValidationApi {
  const stagingStore = useAiStagingStore()
  const canvasStore = useFlowCanvasStore()

  /** 校验用图：默认带 Staging persist 过滤，表示将落盘预览 */
  const persistGraph = computed(() => buildCanvasPersistGraph())
  const serverIssues = ref<FlowIssueRecord[]>([])
  let debounceTimer: ReturnType<typeof setTimeout> | null = null
  let requestSeq = 0

  /** 不含 viewport；含 Staging pending 与流 id，避免平移缩放狂打校验 */
  const validationKey = computed(() => {
    const graph = stripViewportForCompare(persistGraph.value)
    const stagingUnits = Object.values(stagingStore.unitsById)
    return {
      fingerprint: graphJsonToSnapshotString(graph),
      deferTopology: hasPendingStagingEdgeUnits(stagingUnits),
      projectId: trimId(canvasStore.testProjectId),
      flowId: trimId(canvasStore.testFlowId),
    }
  })

  async function refreshServerIssues() {
    const key = validationKey.value
    const seq = ++requestSeq
    if (!key.projectId && !key.flowId) {
      serverIssues.value = []
      return
    }
    try {
      const res = await validateTestFlowGraph('canvas', {
        graphJson: JSON.stringify(persistGraph.value),
        testProjectId: key.projectId || undefined,
        testFlowId: key.flowId || undefined,
        deferTopology: key.deferTopology,
      })
      if (seq !== requestSeq) return
      serverIssues.value = Array.isArray(res?.data?.issues) ? res.data!.issues! : []
    } catch {
      if (seq !== requestSeq) return
      const unavailable: FlowIssueRecord = {
        code: 'VALIDATION_SERVICE_UNAVAILABLE',
        severity: 'ERROR',
        stage: 'canvas',
        message: '校验服务不可用，请稍后重试',
      }
      const prev = serverIssues.value.filter(
        (i) => String(i?.code || '') !== 'VALIDATION_SERVICE_UNAVAILABLE',
      )
      serverIssues.value = [...prev, unavailable]
    }
  }

  watch(
    validationKey,
    (next, prev) => {
      if (prev && (next.projectId !== prev.projectId || next.flowId !== prev.flowId)) {
        serverIssues.value = []
      }
      if (debounceTimer) clearTimeout(debounceTimer)
      debounceTimer = setTimeout(() => {
        void refreshServerIssues()
      }, 320)
    },
    { immediate: true },
  )

  const issues = computed(() => {
    const graph = persistGraph.value
    const floor = validateGraphJson(graph, { persistMinimalOnly: true })
    const fromServer = serverIssues.value
      .map((issue) => mapServerIssue(issue, graph))
      .filter((x): x is FlowCanvasValidationIssue => x != null)
    return dedupeCanvasIssues([...issuesFromGraphValidation(floor, graph), ...fromServer])
  })

  const errorNodeIds = computed(() => collectIssueNodeIds(issues.value, 'error'))
  const warningNodeIds = computed(() => collectIssueNodeIds(issues.value, 'warning'))
  const errorCount = computed(
    () => issues.value.filter((i) => i.level === 'error').length,
  )

  return {
    issues,
    errorNodeIds,
    warningNodeIds,
    errorCount,
    serverIssues,
  }
}

/** 页面级单例：校验条与节点外壳共用 */
export function useFlowValidation() {
  if (!singleton) {
    singleton = createFlowValidation()
  }
  return singleton
}

/** 测试用：清空单例，避免跨 Pinia 实例复用旧 store */
export function resetFlowValidationForTests() {
  singleton = null
}
