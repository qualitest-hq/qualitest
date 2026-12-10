<template>
  <div class="field">
    <label>超时时间（ms）</label>
    <input
        :value="timeoutVal"
        min="0"
        placeholder="30000"
        step="1000"
        type="number"
        @input="onTimeoutInput"
    />
    <div class="field__hint">单次 HTTP 请求最长等待；留空则执行时沿用环境配置</div>
  </div>

  <div class="field-group">
    <div class="field-group__title">成功判定</div>
    <div class="field">
      <label>HTTP 状态校验</label>
      <select :value="successStatusMode" @change="onSuccessStatusModeChange">
        <option value="2xx">仅 2xx（默认）</option>
        <option value="whitelist">白名单（如 200,401）</option>
        <option value="off">关闭（任意状态码继续）</option>
      </select>
      <div v-if="statusHint" class="field__hint">{{ statusHint }}</div>
      <input
          v-if="successStatusMode === 'whitelist'"
          class="field__inline"
          :value="successStatusValuesText"
          placeholder="200,401"
          @change="onSuccessStatusValuesChange"
      />
    </div>
    <div class="field">
      <label>业务 Code 校验</label>
      <select :value="successCheckMode" @change="onSuccessCheckModeChange">
        <option v-if="defaultBizCodeMode === 'off'" value="off">关闭（不校验业务码）</option>
        <option value="inherit">继承项目响应约定</option>
        <option v-if="defaultBizCodeMode !== 'off'" value="off">关闭（不校验业务码）</option>
      </select>
      <div class="field__hint">{{ bizCodeHint }}</div>
    </div>
  </div>

  <div class="field-group">
    <div class="field-group__title">重试直到通过</div>
    <div class="field">
      <label>最多请求次数</label>
      <input
          :value="retryMaxAttempts"
          :max="RETRY_UNTIL_MAX_ATTEMPTS"
          :min="1"
          :placeholder="String(RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS)"
          step="1"
          type="number"
          @change="onRetryMaxAttemptsChange"
      />
      <div class="field__hint">默认 1（本节点只请求一次）。大于 1 时，未通过会按下方间隔再次请求</div>
    </div>
    <div v-if="retryMaxAttemptsNum > 1" class="field">
      <label>间隔（ms）</label>
      <input
          :value="retryIntervalMs"
          :max="RETRY_UNTIL_MAX_INTERVAL_MS"
          :min="0"
          :placeholder="String(RETRY_UNTIL_DEFAULT_INTERVAL_MS)"
          step="100"
          type="number"
          @change="onRetryIntervalMsChange"
      />
      <div class="field__hint">相邻两次请求之间的等待时间</div>
    </div>
    <div class="field">
      <label>通过条件（可选）</label>
      <DebugAssertEditor
          v-model="retryUntilRulesModel"
          :trial-body="trialBody"
          :trial-source="trialSource"
      />
      <div class="field__hint">
        每条含左值、运算符、右值，须全部满足才算本步最终通过（例如 http.body.data.status eq PAID）。
        不配则只看上方 HTTP 状态与业务 Code；适合等异步业务状态到位时反复查询
      </div>
    </div>
  </div>

  <div class="field http-prop-extracts">
    <label>响应提取</label>
    <DebugExtractEditor v-model="extractsModel" :auto-seed-row="false" :trial-body="trialBody" />
  </div>

  <SnapshotPropertySection :node="node" />
  <AlwaysRunPropertySection :node="node" />
</template>

<script setup>
/**
 * HTTP / 外联 HTTP 共用执行属性：超时、成功判定、重试直到通过、响应提取、快照、始终执行。
 */
import { computed } from 'vue'

import DebugAssertEditor from '@/views/project/testProject/components/DebugAssertEditor.vue'
import DebugExtractEditor from '@/views/project/testProject/components/DebugExtractEditor.vue'
import {
  RETRY_UNTIL_DEFAULT_INTERVAL_MS,
  RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS,
  RETRY_UNTIL_MAX_ATTEMPTS,
  RETRY_UNTIL_MAX_INTERVAL_MS,
} from '@/utils/flow/retryUntilConstants'

import AlwaysRunPropertySection from './AlwaysRunPropertySection.vue'
import SnapshotPropertySection from './SnapshotPropertySection.vue'
import { useFlowNodes } from '../../composables/useFlowNodes'
import { useFlowTrialBody } from '../../composables/useFlowTrialBody'

const props = defineProps({
  node: { type: Object, required: true },
  defaultBizCodeMode: { type: String, default: 'inherit' },
  statusHint: { type: String, default: '' },
  bizCodeHint: { type: String, default: '' },
})

const { trialBody, trialSource } = useFlowTrialBody({ node: () => props.node })
const { patchNodeData } = useFlowNodes()

const timeoutVal = computed(() => {
  const v = props.node?.data?.timeoutMs
  return v != null && v !== '' ? v : ''
})

function currentSuccessCheck() {
  const sc = props.node?.data?.successCheck
  return sc && typeof sc === 'object' && !Array.isArray(sc) ? { ...sc } : {}
}

const successCheckMode = computed(() => {
  const mode = props.node?.data?.successCheck?.bizCode?.mode
  if (mode === 'off' || mode === 'inherit') return mode
  return props.defaultBizCodeMode === 'off' ? 'off' : 'inherit'
})

const successStatusMode = computed(() => {
  const mode = props.node?.data?.successCheck?.status?.mode
  if (mode === 'off' || mode === 'whitelist') return mode
  return '2xx'
})

const successStatusValuesText = computed(() => {
  const values = props.node?.data?.successCheck?.status?.successValues
  if (!Array.isArray(values) || !values.length) return '200,401'
  return values.join(',')
})

const extractsModel = computed({
  get() {
    return props.node?.data?.extracts || []
  },
  set(val) {
    applyPatch({ extracts: val })
  },
})

const retryMaxAttempts = computed(() => {
  const raw = props.node?.data?.retryUntil?.maxAttempts
  if (raw == null || String(raw).trim() === '') return String(RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS)
  return String(raw)
})

const retryMaxAttemptsNum = computed(() => {
  const n = Number(retryMaxAttempts.value)
  return Number.isFinite(n) && n >= 1 ? Math.trunc(n) : RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS
})

const retryIntervalMs = computed(() => {
  const raw = props.node?.data?.retryUntil?.intervalMs
  if (raw == null || String(raw).trim() === '') return String(RETRY_UNTIL_DEFAULT_INTERVAL_MS)
  return String(raw)
})

const retryUntilRulesModel = computed({
  get() {
    const until = props.node?.data?.retryUntil?.until
    return Array.isArray(until) ? until : []
  },
  set(val) {
    patchRetryUntil({ until: Array.isArray(val) ? val : [] })
  },
})

function applyPatch(patch) {
  patchNodeData(props.node.id, patch)
}

function patchSuccessCheck(partial) {
  const next = { ...currentSuccessCheck(), ...partial }
  applyPatch({ successCheck: next })
}

function onSuccessCheckModeChange(e) {
  const biz = { ...(currentSuccessCheck().bizCode || {}) }
  biz.mode = e.target.value === 'off' ? 'off' : 'inherit'
  patchSuccessCheck({ bizCode: biz })
}

function onSuccessStatusModeChange(e) {
  const mode = e.target.value
  if (mode === '2xx') {
    const { status, ...rest } = currentSuccessCheck()
    applyPatch({ successCheck: Object.keys(rest).length ? rest : null })
    return
  }
  if (mode === 'off') {
    patchSuccessCheck({ status: { mode: 'off' } })
    return
  }
  const existing = props.node?.data?.successCheck?.status?.successValues
  const successValues =
    Array.isArray(existing) && existing.length ? existing : [200, 401, 403]
  patchSuccessCheck({ status: { mode: 'whitelist', successValues } })
}

function onSuccessStatusValuesChange(e) {
  const raw = String(e.target.value || '')
  const successValues = raw
    .split(/[,，\s]+/)
    .map((s) => Number(s.trim()))
    .filter((n) => Number.isInteger(n) && n > 0)
  patchSuccessCheck({
    status: {
      mode: 'whitelist',
      successValues: successValues.length ? successValues : [200, 401, 403],
    },
  })
}

function patchRetryUntil(partial) {
  const current = props.node?.data?.retryUntil
  const base =
    current && typeof current === 'object' && !Array.isArray(current)
      ? { ...current }
      : {}
  const next = { ...base, ...partial }
  let maxAttempts = Number(next.maxAttempts)
  if (!Number.isFinite(maxAttempts) || maxAttempts < 1) {
    maxAttempts = RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS
  }
  maxAttempts = Math.min(RETRY_UNTIL_MAX_ATTEMPTS, Math.trunc(maxAttempts))
  let intervalMs = Number(next.intervalMs)
  if (!Number.isFinite(intervalMs) || intervalMs < 0) {
    intervalMs = RETRY_UNTIL_DEFAULT_INTERVAL_MS
  }
  intervalMs = Math.min(RETRY_UNTIL_MAX_INTERVAL_MS, Math.trunc(intervalMs))
  const until = Array.isArray(next.until)
    ? next.until.filter((r) => r && String(r.left || '').trim())
    : []
  if (maxAttempts <= 1 && until.length === 0) {
    applyPatch({ retryUntil: null })
    return
  }
  const payload = { maxAttempts, intervalMs }
  if (until.length) payload.until = until
  applyPatch({ retryUntil: payload })
}

function onRetryMaxAttemptsChange(e) {
  const n = Number(e.target.value)
  patchRetryUntil({
    maxAttempts: Number.isFinite(n) ? n : RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS,
  })
}

function onRetryIntervalMsChange(e) {
  const n = Number(e.target.value)
  patchRetryUntil({
    intervalMs: Number.isFinite(n) ? n : RETRY_UNTIL_DEFAULT_INTERVAL_MS,
  })
}

function onTimeoutInput(e) {
  const raw = e.target.value
  applyPatch({ timeoutMs: raw === '' ? null : Number(raw) })
}
</script>

<style scoped lang="scss">
.field-group {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 4px;
}

.field-group__title {
  font-size: 12px;
  font-weight: 600;
  color: var(--pd-text);
}

.field__inline {
  margin-top: 6px;
  width: 100%;
  box-sizing: border-box;
  padding: 4px 8px;
  border-radius: 6px;
  border: 1px solid var(--pd-border-subtle);
  font-size: 12px;
}
</style>
