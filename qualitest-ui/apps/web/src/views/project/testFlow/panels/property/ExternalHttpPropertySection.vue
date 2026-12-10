<template>
  <div class="http-prop-card">
    <div class="field">
      <label>HTTP 方法</label>
      <select :value="httpMethod" @change="onMethodChange">
        <option v-for="m in HTTP_METHODS" :key="m" :value="m">{{ m }}</option>
      </select>
    </div>
    <div class="field">
      <label>外联 URL</label>
      <input
          :value="node.data.url || ''"
          placeholder="https://oauth.example.com/token 或 {{env.oauthTokenUrl}}"
          type="text"
          @input="onUrlInput"
      />
      <div class="field__hint">支持 http/https；凭证用 asset.* / env.* 占位符</div>
    </div>
    <div class="field">
      <label>Headers</label>
      <FlowKeyValueEditor
          :columns="EXTERNAL_KV_COLUMNS"
          :rows="headersRows"
          add-label="＋ 添加 Header"
          @update:rows="onHeadersRows"
      />
    </div>
    <div class="field">
      <label>Cookies</label>
      <FlowKeyValueEditor
          :columns="EXTERNAL_KV_COLUMNS"
          :rows="cookiesRows"
          add-label="＋ 添加 Cookie"
          @update:rows="onCookiesRows"
      />
    </div>
    <div class="field">
      <label>Query</label>
      <FlowKeyValueEditor
          :columns="EXTERNAL_KV_COLUMNS"
          :rows="queryRows"
          add-label="＋ 添加参数"
          @update:rows="onQueryRows"
      />
    </div>
    <div class="field">
      <label>Request Body</label>
      <textarea
          :value="bodyText"
          placeholder="grant_type=client_credentials&client_id={{asset.oauth.clientId}}"
          rows="5"
          @input="onBodyInput"
      />
      <div class="field__hint">字符串正文；有 body 时请同时在 Headers 填写 Content-Type</div>
    </div>
    <div class="field http-prop-scripts">
      <label>前置脚本（preRequestScript）</label>
      <ApiScriptWorkbench
          :min-height="120"
          :model-value="node.data.preRequestScript || ''"
          phase="pre"
          @update:model-value="onPreRequestScriptChange"
      />
    </div>
    <div class="field http-prop-scripts">
      <label>后置脚本（postRequestScript）</label>
      <ApiScriptWorkbench
          :min-height="120"
          :model-value="node.data.postRequestScript || ''"
          phase="post"
          @update:model-value="onPostRequestScriptChange"
      />
      <div class="field__hint">使用 api.request / api.response，与项目接口调试脚本一致</div>
    </div>
  </div>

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
        <option value="off">关闭（不校验业务码）</option>
        <option value="inherit">继承项目响应约定</option>
      </select>
      <div class="field__hint">外联节点默认关闭业务码；探活等场景可配合上方状态白名单</div>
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
    </div>
    <div class="field">
      <label>通过条件（可选）</label>
      <DebugAssertEditor
          v-model="retryUntilRulesModel"
          :trial-body="trialBody"
          :trial-source="trialSource"
      />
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
 * 外联 HTTP（http-external）属性：URL / method / requestValue 四桶、脚本、成功判定、重试、提取。
 */
import { computed } from 'vue'

import DebugAssertEditor from '@/views/project/testProject/components/DebugAssertEditor.vue'
import DebugExtractEditor from '@/views/project/testProject/components/DebugExtractEditor.vue'
import ApiScriptWorkbench from '@/components/script/ApiScriptWorkbench.vue'
import {
  RETRY_UNTIL_DEFAULT_INTERVAL_MS,
  RETRY_UNTIL_DEFAULT_MAX_ATTEMPTS,
  RETRY_UNTIL_MAX_ATTEMPTS,
  RETRY_UNTIL_MAX_INTERVAL_MS,
} from '@/utils/flow/retryUntilConstants'

import FlowKeyValueEditor from '../../components/FlowKeyValueEditor.vue'
import AlwaysRunPropertySection from './AlwaysRunPropertySection.vue'
import SnapshotPropertySection from './SnapshotPropertySection.vue'
import { useFlowTrialBody } from '../../composables/useFlowTrialBody'
import { useFlowNodes } from '../../composables/useFlowNodes'
import { HTTP_METHODS } from '../../utils/httpWorkbenchUtils'
import {
  EXTERNAL_KV_COLUMNS,
  mapBucketToRows,
  normalizeExternalRequestValue,
  rowsToMapBucket,
} from '../../utils/externalHttpRequestValue'

const props = defineProps({
  node: { type: Object, required: true },
})

const { trialBody, trialSource } = useFlowTrialBody({ node: () => props.node })
const { patchNodeData } = useFlowNodes()

const httpMethod = computed(() => String(props.node?.data?.method || 'GET').toUpperCase())

const requestValue = computed(() =>
  normalizeExternalRequestValue(props.node?.data?.requestValue),
)

const headersRows = computed(() => mapBucketToRows(requestValue.value.headers))
const cookiesRows = computed(() => mapBucketToRows(requestValue.value.cookies))
const queryRows = computed(() => mapBucketToRows(requestValue.value.query))
const bodyText = computed(() => requestValue.value.body)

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
  if (mode === 'inherit') return 'inherit'
  return 'off'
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

function patchRequestValue(partial) {
  const base = normalizeExternalRequestValue(props.node?.data?.requestValue)
  applyPatch({
    requestValue: { ...base, ...partial },
  })
}

function onMethodChange(e) {
  applyPatch({ method: e.target.value })
}

function onUrlInput(e) {
  applyPatch({ url: e.target.value })
}

function onHeadersRows(rows) {
  patchRequestValue({ headers: rowsToMapBucket(rows) })
}

function onCookiesRows(rows) {
  patchRequestValue({ cookies: rowsToMapBucket(rows) })
}

function onQueryRows(rows) {
  patchRequestValue({ query: rowsToMapBucket(rows) })
}

function onBodyInput(e) {
  patchRequestValue({ body: e.target.value })
}

function onPreRequestScriptChange(val) {
  applyPatch({ preRequestScript: val })
}

function onPostRequestScriptChange(val) {
  applyPatch({ postRequestScript: val })
}

function onTimeoutInput(e) {
  const raw = e.target.value
  applyPatch({ timeoutMs: raw === '' ? null : Number(raw) })
}

function patchSuccessCheck(partial) {
  const next = { ...currentSuccessCheck(), ...partial }
  applyPatch({ successCheck: next })
}

function onSuccessCheckModeChange(e) {
  const biz = { ...(currentSuccessCheck().bizCode || {}) }
  biz.mode = e.target.value === 'inherit' ? 'inherit' : 'off'
  patchSuccessCheck({ bizCode: biz })
}

function onSuccessStatusModeChange(e) {
  const mode = e.target.value
  if (mode === '2xx') {
    const { status, ...rest } = currentSuccessCheck()
    patchSuccessCheck(rest)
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
</script>

<style scoped lang="scss">
.http-prop-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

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

textarea {
  width: 100%;
  padding: 6px 8px;
  border-radius: 6px;
  border: 1px solid var(--pd-border-subtle);
  font-size: 11px;
  font-family: ui-monospace, Consolas, monospace;
  resize: vertical;
  box-sizing: border-box;
}

.http-prop-scripts {
  :deep(.api-script-workbench) {
    grid-template-columns: minmax(0, 1fr);
  }

  :deep(.api-script-workbench__aside) {
    display: none;
  }
}
</style>