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

  <HttpExecutionPropertySection
      :node="node"
      default-biz-code-mode="off"
      biz-code-hint="外联节点默认关闭业务码；探活等场景可配合上方状态白名单"
  />
</template>

<script setup>
/**
 * 外联 HTTP（http-external）属性：URL / method / requestValue 四桶、脚本 + 公共 HTTP 执行属性。
 */
import { computed } from 'vue'

import ApiScriptWorkbench from '@/components/script/ApiScriptWorkbench.vue'

import FlowKeyValueEditor from '../../components/FlowKeyValueEditor.vue'
import HttpExecutionPropertySection from './HttpExecutionPropertySection.vue'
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

const { patchNodeData } = useFlowNodes()

const httpMethod = computed(() => String(props.node?.data?.method || 'GET').toUpperCase())

const requestValue = computed(() =>
  normalizeExternalRequestValue(props.node?.data?.requestValue),
)

const headersRows = computed(() => mapBucketToRows(requestValue.value.headers))
const cookiesRows = computed(() => mapBucketToRows(requestValue.value.cookies))
const queryRows = computed(() => mapBucketToRows(requestValue.value.query))
const bodyText = computed(() => requestValue.value.body)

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
</script>

<style scoped lang="scss">
.http-prop-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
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
