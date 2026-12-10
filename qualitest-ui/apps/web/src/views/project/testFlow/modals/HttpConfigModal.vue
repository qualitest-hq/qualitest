<template>
  <Teleport to="body">
    <div v-if="visible" class="http-modal-overlay" @click.self="close">
      <div aria-labelledby="httpModalTitle" class="http-modal" role="dialog">
        <div class="http-modal__head">
          <div class="http-modal__head-main">
            <div id="httpModalTitle" class="http-modal__title">HTTP 接口配置</div>
            <div class="http-modal__subtitle">编辑完整有效请求；测值留在节点，结构写回所绑接口</div>
          </div>
          <div class="http-modal__actions">
            <button class="btn btn--ghost" type="button" @click="clearOverrides">清除测值覆盖</button>
            <button class="btn btn--ghost" type="button" @click="close">取消</button>
            <button class="btn btn--primary" type="button" @click="save">保存</button>
          </div>
        </div>
        <div class="http-modal__body">
          <aside class="http-modal__apis">
            <div class="http-modal__apis-head">API 列表</div>
            <div class="api-picker__search-wrap">
              <input
                  v-model="apiSearch"
                  class="api-picker__search"
                  placeholder="关键字 / URL / Method"
                  type="search"
              />
            </div>
            <div class="api-picker__meta">{{ apiMeta }}</div>
            <div class="api-picker__list">
              <template v-if="groupedApis.length">
                <template v-for="group in groupedApis" :key="group.name">
                  <div class="api-picker__group">{{ group.name }}</div>
                  <button
                      v-for="api in group.apis"
                      :key="api.testProjectApiId"
                      :class="{ 'is-selected': String(draft?.testProjectApiId) === String(api.testProjectApiId) }"
                      class="api-picker__item"
                      type="button"
                      @click="selectApi(api.testProjectApiId)"
                  >
                    <span :class="getMethodBadgeClass(api.httpMethod)">{{ api.httpMethod || '—' }}</span>
                    <span class="api-picker__item-body">
                      <span class="api-picker__item-name">{{ api.apiName || api.label }}</span>
                      <span class="api-picker__item-path">{{ api.apiPath || '' }}</span>
                    </span>
                  </button>
                </template>
              </template>
              <div v-else class="api-picker__empty">无匹配接口</div>
            </div>
          </aside>
          <main class="http-modal__workbench">
            <template v-if="draft?.testProjectApiId">
              <div class="debug-url-bar">
                <select v-model="draft.requestConfig.method" class="debug-method-select">
                  <option v-for="m in HTTP_METHODS" :key="m" :value="m">{{ m }}</option>
                </select>
                <input
                    v-model="draft.apiPath"
                    class="debug-url-input"
                    placeholder="/api/path"
                    readonly
                    title="路径跟随所绑 API 资产，不可在节点上覆盖"
                    type="text"
                />
              </div>
              <p v-if="nodeHealthIssues.length" class="http-modal__health-hint">
                有 {{ nodeHealthErrorCount }} 条错误、{{ nodeHealthWarnCount }} 条警告，详见右侧属性面板
              </p>
              <nav class="debug-inner-tablist">
                <button
                    v-for="tab in workbenchTabs"
                    :key="tab.id"
                    :class="{ 'is-active': activeTab === tab.id }"
                    class="debug-inner-tab"
                    type="button"
                    @click="activeTab = tab.id"
                >
                  {{ tab.label }}
                  <span v-if="tab.count > 0" class="debug-tab-count">{{ tab.count }}</span>
                </button>
              </nav>
              <div :class="['debug-inner-panel', { 'debug-inner-panel--body': activeTab === 'body' }]">
                <DebugKvSheet v-if="activeTab === 'headers'" v-model="draft.headerRows" label-key="headers" />
                <DebugKvSheet v-else-if="activeTab === 'query'" v-model="draft.requestConfig.queryParams" label-key="query" />
                <DebugKvSheet v-else-if="activeTab === 'path'" v-model="draft.requestConfig.pathParams" label-key="path" />
                <DebugKvSheet v-else-if="activeTab === 'cookies'" v-model="draft.cookieRows" label-key="cookies" />
                <HttpConfigBodyPanel
                    v-else-if="activeTab === 'body'"
                    ref="bodyPanelRef"
                    v-model="draft.requestConfig.body"
                />
                <div v-else-if="activeTab === 'scripts'" class="http-modal__scripts">
                  <label class="http-modal__script-label">前置脚本（仅本节点）</label>
                  <textarea v-model="nodePreScript" class="http-modal__script-area" rows="6" spellcheck="false" />
                  <label class="http-modal__script-label">后置脚本（仅本节点）</label>
                  <textarea v-model="nodePostScript" class="http-modal__script-area" rows="6" spellcheck="false" />
                </div>
              </div>
            </template>
            <div v-else class="http-modal__empty">
              <div class="http-modal__empty-icon">←</div>
              请从左侧选择项目接口
            </div>
          </main>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
/**
 * HTTP 节点接口配置弹窗。
 * 编辑时展示完整请求：接口定义加上本节点试填值。
 * 保存时试填值写入节点 requestValue，不回写接口试填值。
 * 方法、路径、参数名、类型、是否必填、body.mode 和 schema 写回所绑接口。
 * 同一接口被多条流引用时，结构改一处处处生效。外联 HTTP 不走这个弹窗。
 * 打开后若本节点有语义健康告警（孤儿测值、抽取路径等），在工作台顶部列出。
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

import { getTestProjectApiTree, updateTestProjectApi } from '@/api/project/testProjectApi'

import DebugKvSheet from '../components/DebugKvSheet.vue'
import HttpConfigBodyPanel from '../components/HttpConfigBodyPanel.vue'
import { useFlowNodes } from '../composables/useFlowNodes'
import { useFlowValidation } from '../composables/useFlowValidation'
import { issuesForNode } from '../utils/flowValidationIssues'
import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import { isUrlencodedBodyMode } from '@/views/project/testProject/utils/bodyModeUtils'
import {
  buildWorkbenchFromApiAndNode,
  buildWorkbenchFromApiDetail,
  commitHttpWorkbenchData,
  countFilledRows,
  HTTP_METHODS,
  structureRequestConfigForAsset,
  prepareRequestConfigForAssetPersist,
  copyApiBindingToNodeData,
} from '../utils/httpWorkbenchUtils'
import { resolveCanvasApiDetail } from '../utils/resolveCanvasApiDetail'
import { flattenApiTree } from '../utils/apiPickerUtils'
import { getMethodBadgeClass } from '../constants/flowConfig'
import { isDefaultNodeName } from '../utils/nodeDisplayName'
import { useTemplateFlowDraftStore } from '@/views/project/testProjectTemplate/stores/templateFlowDraftStore'
import { synthesizeTemplateApiCatalog } from '@/views/project/testProjectTemplate/utils/synthesizeTemplateApiTree'

const props = defineProps({
  visible: { type: Boolean, default: false },
  nodeId: { type: String, default: '' },
})

const emit = defineEmits(['update:visible'])

const store = useFlowCanvasStore()
const { issues } = useFlowValidation()
const { replaceNodeData, patchNodeName } = useFlowNodes()

/** 当前弹窗节点上的画布校验问题（含 ERROR / WARNING） */
const nodeHealthIssues = computed(() => issuesForNode(issues.value, props.nodeId))
const nodeHealthErrorCount = computed(
  () => nodeHealthIssues.value.filter((i) => i.level === 'error').length,
)
const nodeHealthWarnCount = computed(
  () => nodeHealthIssues.value.filter((i) => i.level === 'warning').length,
)

const draft = ref(null)
/** 打开/换绑 API 时的资产有效配置，保存时用作差分基线 */
const assetBaseline = ref(null)
/** 当前所绑接口详情，写回时透传 responseConfig / authConfig / bizCodeConfig */
const linkedApiDetail = ref<Record<string, unknown> | null>(null)
const activeTab = ref('headers')
const apiSearch = ref('')
const apiTree = ref([])
const bodyPanelRef = ref(null)

const allApis = computed(() => flattenApiTree(apiTree.value))

const filteredApis = computed(() => {
  const kw = apiSearch.value.trim().toLowerCase()
  if (!kw) return allApis.value
  return allApis.value.filter((a) => {
    const name = (a.apiName || '').toLowerCase()
    const path = (a.apiPath || '').toLowerCase()
    const method = (a.httpMethod || '').toLowerCase()
    const group = (a.groupPath || '').toLowerCase()
    return name.includes(kw) || path.includes(kw) || method.includes(kw) || group.includes(kw)
  })
})

const groupedApis = computed(() => {
  const map = new Map()
  filteredApis.value.forEach((api) => {
    const g = api.groupPath || '未分组'
    if (!map.has(g)) map.set(g, [])
    map.get(g).push(api)
  })
  return [...map.entries()].map(([name, apis]) => ({ name, apis }))
})

const apiMeta = computed(() => {
  const total = allApis.value.length
  const filtered = filteredApis.value.length
  return apiSearch.value.trim() ? `匹配 ${filtered} / ${total} 个接口` : `共 ${total} 个接口`
})

const nodePreScript = ref('')
const nodePostScript = ref('')

function loadScriptsFromNode(nodeData: Record<string, unknown> | undefined) {
  nodePreScript.value = nodeData?.preRequestScript != null ? String(nodeData.preRequestScript) : ''
  nodePostScript.value = nodeData?.postRequestScript != null ? String(nodeData.postRequestScript) : ''
}

const workbenchTabs = computed(() => {
  if (!draft.value) return []
  const d = draft.value
  const body = d.requestConfig.body
  let bodyCount = 0
  if (body.mode === 'json' && String(body.json?.example || '').trim()) bodyCount = 1
  if (isUrlencodedBodyMode(body.mode)) bodyCount = countFilledRows(body.urlencoded)
  // form-data：按已填行数显示 Body 标签角标
  if (body.mode === 'form-data' || body.mode === 'formData' || body.mode === 'multipart') {
    bodyCount = countFilledRows(body.formData)
  }
  return [
    { id: 'headers', label: 'Headers', count: countFilledRows(d.headerRows) },
    { id: 'query', label: 'Query', count: countFilledRows(d.requestConfig.queryParams) },
    { id: 'body', label: 'Body', count: bodyCount },
    { id: 'path', label: 'Path', count: countFilledRows(d.requestConfig.pathParams) },
    { id: 'cookies', label: 'Cookies', count: countFilledRows(d.cookieRows) },
    {
      id: 'scripts',
      label: '脚本',
      count: (nodePreScript.value.trim() ? 1 : 0) + (nodePostScript.value.trim() ? 1 : 0),
    },
  ]
})

async function loadApiTree() {
  if (store.canvasMode === 'template') {
    apiTree.value = store.templateApiTree || []
    return
  }
  if (!store.testProjectId) return
  try {
    const res = await getTestProjectApiTree({ testProjectId: store.testProjectId })
    apiTree.value = res?.data ?? res ?? []
  } catch {
    apiTree.value = []
  }
}

/** 换绑接口。草稿用新接口的定义，不把路径和方法抄到节点 data 上。 */
async function selectApi(apiId) {
  try {
    const detail = await resolveCanvasApiDetail(apiId)
    if (!detail) {
      ElMessage.error(store.canvasMode === 'template' ? '未找到预制接口' : '加载接口详情失败')
      return
    }
    linkedApiDetail.value = detail as Record<string, unknown>
    const baseline = buildWorkbenchFromApiDetail(detail)
    assetBaseline.value = baseline
    const node = store.nodes.find((n) => n.id === props.nodeId)
    const nodeData: Record<string, unknown> = {
      ...(node?.data ? { ...(node.data as Record<string, unknown>) } : {}),
      testProjectApiId: String(apiId),
    }
    delete nodeData.apiPath
    delete nodeData.httpMethod
    copyApiBindingToNodeData(nodeData, detail as Record<string, unknown>)
    loadScriptsFromNode(nodeData)
    draft.value = buildWorkbenchFromApiAndNode(detail, nodeData)
    draft.value.apiPath = baseline.apiPath
    activeTab.value = 'headers'
  } catch {
    ElMessage.error('加载接口详情失败')
  }
}

async function openForNode(nodeId) {
  const node = store.nodes.find((n) => n.id === nodeId)
  if (!node) return
  apiSearch.value = ''
  activeTab.value = 'headers'
  loadApiTree()

  const apiId = node.data?.testProjectApiId
  loadScriptsFromNode((node.data || {}) as Record<string, unknown>)
  if (!apiId) {
    linkedApiDetail.value = null
    draft.value = buildWorkbenchFromApiAndNode(null, node.data || {})
    assetBaseline.value = buildWorkbenchFromApiDetail(null)
    return
  }
  try {
    const detail = await resolveCanvasApiDetail(apiId)
    if (!detail) {
      // 模板无合成 id 时仍可用节点本地 apiPath 打开
      linkedApiDetail.value = null
      draft.value = buildWorkbenchFromApiAndNode(null, node.data || {})
      assetBaseline.value = buildWorkbenchFromApiDetail(null)
      return
    }
    linkedApiDetail.value = detail as Record<string, unknown>
    assetBaseline.value = buildWorkbenchFromApiDetail(detail)
    draft.value = buildWorkbenchFromApiAndNode(detail, node.data || {})
  } catch {
    linkedApiDetail.value = null
    draft.value = buildWorkbenchFromApiAndNode(null, node.data || {})
    assetBaseline.value = buildWorkbenchFromApiDetail(null)
    ElMessage.warning('加载接口详情失败，已用节点本地数据打开')
  }
}

function close() {
  emit('update:visible', false)
  draft.value = null
  assetBaseline.value = null
  linkedApiDetail.value = null
}

function serializeApiJsonColumn(raw: unknown): string | undefined {
  if (raw == null) return undefined
  if (typeof raw === 'string') {
    const trimmed = raw.trim()
    return trimmed.length ? trimmed : undefined
  }
  try {
    return JSON.stringify(raw)
  } catch {
    return undefined
  }
}

function clearOverrides() {
  if (!draft.value || !assetBaseline.value) {
    ElMessage.warning('请先选择项目接口')
    return
  }
  // 测值恢复为资产默认；保留当前 headers/cookies
  const restored = JSON.parse(JSON.stringify(assetBaseline.value))
  restored.headerRows = draft.value.headerRows
  restored.cookieRows = draft.value.cookieRows
  draft.value = restored
  ElMessage.success('已恢复为资产默认测值（保存后生效）')
}

/**
 * 把草稿里的方法、路径和参数定义写回所绑接口，先去掉行上的值和 JSON 示例。
 * 不传 requestValue，接口已有试填值保持不动。节点试填值由随后的 commit 写入 requestValue。
 * 项目模式调更新接口；模板模式写回当前模板草稿里的对应预制口，并刷新画布接口目录。
 */
async function persistHttpStructure(current: NonNullable<typeof draft.value>) {
  const requestConfig = structureRequestConfigForAsset(prepareRequestConfigForAssetPersist(current))
  const sharedColumns = linkedApiDetail.value || {}
  if (store.canvasMode === 'template') {
    const draftStore = useTemplateFlowDraftStore()
    const apis = draftStore.patchTemplateApiStructure(
      String(current.testProjectApiId),
      current.apiPath,
      requestConfig,
      {
        responseConfig: sharedColumns.responseConfig,
        authConfig: sharedColumns.authConfig,
        bizCodeConfig: sharedColumns.bizCodeConfig,
      },
    )
    if (!apis) {
      throw new Error('未找到所绑预制接口')
    }
    const { tree, catalog } = synthesizeTemplateApiCatalog(apis)
    store.setTemplateApiContext(tree, catalog)
    return
  }
  const payload: Record<string, unknown> = {
    testProjectApiId: current.testProjectApiId,
    testProjectId: store.testProjectId,
    apiPath: current.apiPath,
    requestConfig: JSON.stringify(requestConfig),
  }
  const responseConfig = serializeApiJsonColumn(sharedColumns.responseConfig)
  const authConfig = serializeApiJsonColumn(sharedColumns.authConfig)
  const bizCodeConfig = serializeApiJsonColumn(sharedColumns.bizCodeConfig)
  if (responseConfig !== undefined) payload.responseConfig = responseConfig
  if (authConfig !== undefined) payload.authConfig = authConfig
  if (bizCodeConfig !== undefined) payload.bizCodeConfig = bizCodeConfig
  const res = await updateTestProjectApi(payload)
  const code = res?.code ?? res?.data?.code
  if (code != null && Number(code) !== 200) {
    throw new Error(res?.msg || res?.data?.msg || '写回接口结构失败')
  }
  await store.loadProjectApiCatalog()
}

/** 校验草稿后，测值写入节点，结构写回所绑接口。 */
async function save() {
  if (!draft.value?.testProjectApiId) {
    ElMessage.warning('请先选择项目接口')
    return
  }
  if (draft.value.requestConfig.body?.mode === 'json' && !bodyPanelRef.value?.applyJsonTextBeforeSave()) {
    ElMessage.warning('JSON Body 格式不正确')
    activeTab.value = 'body'
    return
  }
  const node = store.nodes.find((n) => n.id === props.nodeId)
  if (!node) {
    close()
    return
  }
  try {
    await persistHttpStructure(draft.value)
  } catch (error) {
    const message = error instanceof Error ? error.message : '写回接口结构失败'
    ElMessage.error(message)
    return
  }
  const committed = commitHttpWorkbenchData(
    node.data as Record<string, unknown>,
    draft.value,
    assetBaseline.value,
  )
  if (nodePreScript.value.trim()) {
    committed.preRequestScript = nodePreScript.value
  } else {
    delete committed.preRequestScript
  }
  if (nodePostScript.value.trim()) {
    committed.postRequestScript = nodePostScript.value
  } else {
    delete committed.postRequestScript
  }
  replaceNodeData(props.nodeId, committed)
  const shellName = String((node as { name?: string }).name ?? '').trim()
  // 仍是类型默认名（含旧「HTTP」）时，可用接口名覆盖展示名
  if (!shellName || isDefaultNodeName('http', shellName)) {
    const apiName = String(draft.value.apiName ?? '').trim()
    if (apiName) patchNodeName(props.nodeId, apiName)
  }
  ElMessage.success('HTTP 节点参数已更新')
  close()
}

watch(
  () => [props.visible, props.nodeId],
  ([vis, id]) => {
    if (vis && id) openForNode(id)
  },
)
</script>

<style lang="scss">
@use '../styles/flowCanvasTokens.scss' as flow;

/* 弹窗挂载在 body，需在此定义 --pd-* 变量与 .btn */
.http-modal-overlay {
  @include flow.flow-pd-modal-vars;
  --pd-bg-page: #e6f0fb;

  position: fixed;
  inset: 0;
  z-index: 10000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  background: rgba(15, 23, 42, 0.45);
  font-family: "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
  color: var(--pd-text);

  @include flow.flow-pd-buttons-nested(30px, 11px);

  .btn {
    font-family: inherit;
  }
}

.http-modal {
  width: min(1120px, calc(100vw - 32px));
  height: min(760px, calc(100vh - 32px));
  display: flex;
  flex-direction: column;
  background: var(--pd-surface-elevated);
  border: 1px solid var(--pd-border-muted);
  border-radius: var(--pd-radius);
  box-shadow: 0 20px 50px rgba(20, 60, 120, 0.18);
  overflow: hidden;
}

.http-modal__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--pd-divider);
  background: var(--pd-gradient-panel-head);
  flex-shrink: 0;
}

.http-modal__head-main {
  min-width: 0;
}

.http-modal__title {
  font-weight: 600;
  font-size: 14px;
  color: var(--pd-text);
  line-height: 1.3;
}

.http-modal__subtitle {
  margin-top: 2px;
  font-size: 11px;
  color: var(--pd-text-muted);
  line-height: 1.4;
}

.http-modal__actions {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
}

.http-modal__body {
  flex: 1;
  display: flex;
  min-height: 0;
}

.http-modal__apis {
  width: 268px;
  flex-shrink: 0;
  border-right: 1px solid var(--pd-divider);
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--pd-surface);
}

.http-modal__apis-head {
  padding: 8px 10px;
  font-size: 11px;
  font-weight: 600;
  color: var(--pd-text);
  border-bottom: 1px solid var(--pd-divider);
  background: var(--pd-gradient-panel-head);
  flex-shrink: 0;
}

.api-picker__search-wrap {
  padding: 8px 10px 0;
  flex-shrink: 0;
}

.api-picker__search {
  width: 100%;
  height: 30px;
  padding: 0 9px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: 6px;
  background: var(--pd-surface-elevated);
  font-size: 12px;
  font-family: inherit;
  color: var(--pd-text);
  box-sizing: border-box;
  transition: box-shadow 0.15s, border-color 0.15s;

  &::placeholder {
    color: var(--pd-text-muted);
  }

  &:focus {
    outline: none;
    border-color: var(--pd-primary);
    box-shadow: 0 0 0 1px var(--pd-primary) inset;
  }
}

.api-picker__meta {
  padding: 4px 10px 2px;
  font-size: 10px;
  color: var(--pd-text-muted);
  flex-shrink: 0;
}

.api-picker__list {
  flex: 1;
  overflow: auto;
  padding: 2px 6px 8px;
  scrollbar-width: none;

  &::-webkit-scrollbar {
    width: 0;
    height: 0;
  }
}

.api-picker__group {
  padding: 8px 6px 2px;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--pd-text-muted);
}

.api-picker__item {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  width: 100%;
  padding: 6px 7px;
  margin-bottom: 1px;
  border: 1px solid transparent;
  border-radius: var(--pd-radius-sm);
  background: transparent;
  cursor: pointer;
  text-align: left;
  transition: background 0.15s, border-color 0.15s;

  &:hover {
    background: color-mix(in srgb, var(--pd-primary-soft) 65%, #fff);
    border-color: color-mix(in srgb, var(--pd-primary) 18%, transparent);
  }

  &.is-selected {
    border-color: var(--pd-primary);
    background: var(--pd-primary-soft);
    box-shadow: var(--pd-shadow-card);
  }
}

.api-picker__item-body {
  min-width: 0;
}

.api-picker__item-name {
  display: block;
  font-size: 12px;
  font-weight: 600;
  color: var(--pd-text);
  line-height: 1.35;
}

.api-picker__item-path {
  display: block;
  margin-top: 2px;
  font-size: 10px;
  color: var(--pd-text-muted);
  font-family: ui-monospace, Consolas, monospace;
  line-height: 1.4;
  word-break: break-all;
}

.api-picker__empty {
  padding: 24px 16px;
  text-align: center;
  color: var(--pd-text-muted);
  font-size: 12px;
  line-height: 1.5;
}

.http-modal__workbench {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
  padding: 10px 12px;
  overflow: hidden;
  background: var(--pd-surface-elevated);
}

.http-modal__empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 32px 16px;
  text-align: center;
  color: var(--pd-text-muted);
  font-size: 12px;
  line-height: 1.5;
}

.http-modal__empty-icon {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 10px;
  border: 1px dashed var(--pd-border-subtle);
  background: var(--pd-bg-sunken);
  font-size: 16px;
  color: var(--pd-text-muted);
}

/* 必须挂在 .http-modal 下：与 API 调试 DebugUrlBar 类名相同，顶层会污染全局 */
.http-modal .debug-url-bar {
  display: flex;
  gap: 6px;
  padding: 8px 10px;
  margin-bottom: 8px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: var(--pd-radius-sm);
  background: var(--pd-bg-sunken);
  flex-shrink: 0;
}

.http-modal__health-hint {
  margin: 8px 0 0;
  padding: 6px 8px;
  border-radius: 4px;
  background: #fffbeb;
  color: #a16207;
  font-size: 12px;
  line-height: 1.4;
  flex-shrink: 0;
}

.http-modal .debug-method-select {
  width: 88px;
  flex-shrink: 0;
  height: 30px;
  padding: 0 7px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: 6px;
  background: var(--pd-surface-elevated);
  font-size: 11px;
  font-weight: 700;
  font-family: ui-monospace, Consolas, monospace;
  color: var(--pd-text);
  cursor: pointer;
  transition: border-color 0.15s, box-shadow 0.15s;

  &:focus {
    outline: none;
    border-color: var(--pd-primary);
    box-shadow: 0 0 0 1px var(--pd-primary) inset;
  }
}

.http-modal .debug-url-input {
  flex: 1;
  min-width: 0;
  height: 30px;
  padding: 0 9px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: 6px;
  background: var(--pd-surface-elevated);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
  color: var(--pd-text);
  transition: border-color 0.15s, box-shadow 0.15s;

  &::placeholder {
    color: var(--pd-text-muted);
  }

  &:focus {
    outline: none;
    border-color: var(--pd-primary);
    box-shadow: 0 0 0 1px var(--pd-primary) inset;
  }
}

.http-modal .debug-inner-tablist {
  display: flex;
  gap: 0;
  margin-bottom: 8px;
  border-bottom: 1px solid var(--pd-divider);
  flex-wrap: wrap;
  flex-shrink: 0;
}

.http-modal .debug-inner-tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 32px;
  padding: 0 10px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  font-size: 12px;
  font-weight: 600;
  font-family: inherit;
  color: var(--pd-text-muted);
  cursor: pointer;
  transition: color 0.15s, border-color 0.15s;

  &:hover {
    color: var(--pd-text);
  }

  &.is-active {
    color: var(--pd-primary);
    border-bottom-color: var(--pd-primary);
  }
}

.http-modal .debug-tab-count {
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--pd-primary) 12%, #fff);
  color: var(--pd-primary);
  font-size: 10px;
  font-weight: 700;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.http-modal .debug-inner-tab.is-active .debug-tab-count {
  background: var(--pd-primary);
  color: #fff;
}

.http-modal .debug-inner-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 10px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: var(--pd-radius-sm);
  background: var(--pd-surface);

  &--body {
    padding: 0;
    gap: 0;
  }
}

.field__hint {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px 10px;
  text-align: center;
  font-size: 12px;
  color: var(--pd-text-muted);
  line-height: 1.45;
}

.method-badge {
  flex-shrink: 0;
  min-width: 36px;
  padding: 1px 4px;
  text-align: center;
  font-size: 10px;
  font-weight: 700;
  font-family: ui-monospace, Consolas, monospace;
  line-height: 1.5;
  border-radius: 2px;
  background: var(--pd-bg-sunken);
  color: #606266;
  border: 1px solid var(--pd-border-muted);

  &.is-GET { color: #67c23a; border-color: #c2e7b0; background: #f0f9eb; }
  &.is-POST { color: #e6a23c; border-color: #f5dab1; background: #fdf6ec; }
  &.is-PUT { color: #409eff; border-color: #b3d8ff; background: #ecf5ff; }
  &.is-PATCH { color: #909399; border-color: #dcdfe6; background: #f4f4f5; }
  &.is-DELETE { color: #f56c6c; border-color: #fbc4c4; background: #fef0f0; }
}
</style>
