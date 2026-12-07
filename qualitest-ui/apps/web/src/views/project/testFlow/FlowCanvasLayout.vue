<template>
  <div class="flow-canvas-layout flow-canvas-root">
    <header class="flow-canvas-header">
      <div class="flow-canvas-header__brand">
        <button class="flow-canvas-header__back" type="button" @click="emit('back')">
          <svg aria-hidden="true" class="flow-canvas-header__back-icon" viewBox="0 0 24 24">
            <path
                d="M15 18l-6-6 6-6"
                fill="none"
                stroke="currentColor"
                stroke-linecap="round"
                stroke-linejoin="round"
                stroke-width="2"
            />
          </svg>
          {{ backLabel }}
        </button>
        <div class="flow-canvas-header__title-wrap">
          <span class="flow-canvas-header__title">{{ store.flowName || '测试流' }}</span>
          <!-- 有未保存修改时醒目标记（圆点脉冲 + 橙色徽章） -->
          <span
              v-if="store.dirty"
              class="flow-canvas-header__dirty"
              title="画布有未保存的修改"
          >
            <span class="flow-canvas-header__dirty-dot" aria-hidden="true" />
            未保存
          </span>
          <!-- 写锁占用提示：本页持锁 / 他人占用 / 外部改图短暂提示 -->
          <span
              v-if="leaseBadge"
              :class="[
                'flow-canvas-header__lease',
                leaseBadge.kind === 'self' ? 'is-self' : 'is-other',
              ]"
              :title="leaseBadge.text"
          >
            {{ leaseBadge.text }}
          </span>
          <!-- 活动场景环境已启用插件的顶栏徽章 -->
          <span
              v-for="badge in pluginBadges"
              :key="badge.pluginId + '-' + badge.id"
              class="flow-canvas-header__plugin-badge"
              :class="'is-' + (badge.tone || 'info')"
              :title="badge.pluginId"
          >
            {{ badge.text }}
          </span>
        </div>
      </div>
      <!-- 当前环境已启用插件声明的顶栏横幅 -->
      <div
          v-for="banner in pluginBanners"
          :key="'plugin-banner-' + banner.pluginId + '-' + banner.id"
          class="flow-canvas-header__plugin-banner"
          :class="'is-' + (banner.tone || 'info')"
          role="status"
      >
        <span>{{ banner.text }}</span>
      </div>
      <!-- 外部写入冲突条幅：图 / 鉴权 / 素材 -->
      <div
          v-for="banner in externalConflictBanners"
          :key="banner.id"
          class="flow-canvas-header__external-banner"
          role="status"
      >
        <span>{{ banner.text }}</span>
        <button class="btn btn--ghost" type="button" @click="banner.onAccept">
          {{ banner.acceptLabel }}
        </button>
        <button class="btn btn--ghost" type="button" @click="banner.onDismiss">
          稍后
        </button>
      </div>
      <div class="flow-canvas-header__actions">
        <ProjectRunHubEntry
            v-if="!isTemplateCanvas && store.testProjectId"
            :test-project-id="store.testProjectId"
            variant="icon"
            button-class="flow-canvas-header__icon-btn"
            icon-class="flow-canvas-header__header-icon"
        />
        <button
            v-if="!isTemplateCanvas"
            type="button"
            class="flow-canvas-header__icon-btn"
            title="项目设置"
            aria-label="项目设置"
            @click="openProjectSetting"
        >
          <svg-icon class="flow-canvas-header__header-icon" icon-class="system"/>
        </button>
        <button
            v-if="!isTemplateCanvas"
            type="button"
            class="flow-canvas-header__icon-btn"
            title="API"
            aria-label="跳转到 API 工作台"
            @click="openApiWorkspace"
        >
          <svg-icon class="flow-canvas-header__header-icon" icon-class="project-api"/>
        </button>
        <button :disabled="!canUndo" class="btn btn--ghost" title="撤销" type="button" @click="undo">
          ↩ 撤销
        </button>
        <div
            ref="tidySplitEl"
            :class="{ 'is-open': tidyMenuOpen, 'is-disabled': !canEditFlow || isTemplateCanvas }"
            class="tidy-split"
        >
          <el-tooltip :content="tidyMainTip" :disabled="tidyMenuOpen" placement="bottom">
            <button
                :disabled="!canEditFlow || isTemplateCanvas"
                class="tidy-split__main"
                type="button"
                @click="runTidy()"
            >
              {{ tidyLabel }}
            </button>
          </el-tooltip>
          <button
              :aria-expanded="tidyMenuOpen"
              :disabled="!canEditFlow || isTemplateCanvas"
              aria-haspopup="menu"
              aria-label="选择排版方式"
              class="tidy-split__more"
              type="button"
              @click.stop="tidyMenuOpen = !tidyMenuOpen"
          >
            <span aria-hidden="true" class="tidy-split__caret"/>
          </button>
          <div v-if="tidyMenuOpen" class="tidy-split__menu" role="menu">
            <button
                v-for="preset in FLOW_LAYOUT_PRESETS"
                :key="preset.id"
                :class="{ 'is-active': preset.id === layoutPresetId }"
                class="tidy-split__item"
                role="menuitem"
                type="button"
                @click="pickTidyPreset(preset.id)"
            >
              {{ preset.label }}
            </button>
          </div>
        </div>
        <button
            v-if="canEditFlow"
            class="btn"
            type="button"
            @click="importModalVisible = true"
        >导入</button>
        <button
            v-if="canExportFlow"
            class="btn"
            type="button"
            @click="exportDrawerVisible = true"
        >导出</button>
        <button
            :disabled="!canUseAiDesign"
            :title="aiAssistantTitle"
            class="btn btn--ai"
            type="button"
            @click="handleOpenAiDesign"
        >
          AI 助手
          <span v-if="stagingPendingCount > 0" class="flow-canvas-header__ai-badge">{{ stagingPendingCount }}</span>
        </button>
        <button
            v-if="stagingPendingCount > 0 && canEditFlow"
            :disabled="stagingBatchBusy || stagingPendingConfirmCount === 0"
            :title="stagingConfirmAllTitle"
            class="btn btn--ghost"
            type="button"
            @click="handleConfirmAllPending"
        >
          {{ stagingConfirmAllLabel }}
        </button>
        <button
            v-if="stagingBatchPausedOnUnitId && canEditFlow"
            :disabled="stagingBatchBusy"
            class="btn btn--ghost"
            title="跳过失败项，继续确认其余待确认变更"
            type="button"
            @click="handleResumeConfirmAllPending"
        >
          跳过失败继续
        </button>
        <FlowCanvasHelpPopover v-model:open="helpOpen" />
        <button
            v-if="!isTemplateCanvas"
            :disabled="store.loading || !canEditFlow || refreshAuthLoading"
            :title="canEditFlow ? '清除节点上误落的设计期托管头；开跑时按项目配置自动带（进 Staging 确认）' : (editDeniedReason || '当前无法编辑')"
            class="btn btn--ghost"
            type="button"
            @click="handleRefreshAuthHeaders"
        >
          {{ refreshAuthLoading ? '处理中…' : '清除托管头' }}
        </button>
        <!-- dirty 时文案改为「保存更改」，并加橙色强调样式；pending 时角标提示 -->
        <button
            :disabled="store.loading || !canEditFlow"
            :title="saveButtonTitle"
            :class="['btn', 'btn--primary', { 'is-dirty': store.dirty && !store.loading }]"
            type="button"
            @click="handleSave"
        >
          {{ store.loading ? '保存中…' : (store.dirty ? '保存更改' : '保存') }}
          <span v-if="stagingPendingCount > 0" class="flow-canvas-header__ai-badge">{{ stagingPendingCount }}</span>
        </button>
      </div>
    </header>

    <div
        :class="{
          'is-left-collapsed': store.ui.leftCollapsed,
          'is-right-closed': !store.isRightPanelVisible,
        }"
        class="flow-canvas-app-body app-body"
    >
      <LeftPanel />

      <div
          :class="{ 'is-ai-dock-open': store.aiDesignPanelOpen }"
          class="canvas-wrap"
      >
        <button
            v-if="store.ui.leftCollapsed"
            class="left-panel-expand"
            type="button"
            @click="store.ui.leftCollapsed = false"
        >
          展开左栏
        </button>
        <div class="canvas-wrap__viewport">
          <FlowValidationBar />
          <VueFlow
              :id="FLOW_VUE_FLOW_ID"
              v-model:edges="store.edges"
              v-model:nodes="store.nodes"
              :default-viewport="store.viewport"
              :edge-types="edgeTypes"
              :max-zoom="2"
              :min-zoom="0.25"
              :node-types="nodeTypes"
              :nodes-connectable="canEditFlow"
              :nodes-draggable="canEditFlow"
              :elements-selectable="true"
              :pan-on-drag="true"
              :zoom-on-scroll="true"
              class="flow-canvas-vue-flow"
              :selection-key-code="true"
              @connect="onConnect"
              @dragover="onCanvasDragOver"
              @drop="onCanvasDrop"
              @edge-click="onEdgeClick"
              @node-click="onNodeClick"
              @node-context-menu="onNodeContextMenu"
              @node-drag-start="onNodeDragStart"
              @node-drag-stop="onNodeDragStop"
              @pane-click="onPaneClick"
              @edges-change="onEdgesChange"
              @nodes-change="onNodesChange"
              @nodes-initialized="onNodesInitialized"
          >
            <Background :gap="20" :size="1" color="rgba(11, 110, 220, 0.06)" />
            <MiniMap
                v-if="showMinimap"
                :height="minimapHeight"
                :mask-border-radius="minimapMaskBorderRadius"
                :mask-color="minimapMaskColor"
                :mask-stroke-color="minimapMaskStrokeColor"
                :mask-stroke-width="1"
                :node-color="minimapNodeColor"
                :node-stroke-color="minimapNodeStrokeColor"
                :node-stroke-width="2"
                :pannable="true"
                :width="minimapWidth"
                :zoomable="false"
                aria-label="画布小地图导航"
                class="flow-canvas-minimap"
                position="bottom-right"
                @node-click="onMinimapNodeClick"
                @node-dblclick="onMinimapNodeDblClick"
            >
              <template
                  v-for="nodeType in minimapNodeTypes"
                  :key="nodeType"
                  #[`node-${nodeType}`]="nodeProps"
              >
                <FlowMinimapNode v-bind="nodeProps" />
              </template>
            </MiniMap>
            <AiStagingEdgeFlush />
          </VueFlow>
        </div>
        <FlowCanvasOverlay
            :is-fullscreen="isFullscreen"
            :is-scenario-run-active="isScenarioRunActive"
            :minimap-visible="store.ui.minimapVisible"
            @toggle-fullscreen="emit('toggle-fullscreen')"
            @toggle-minimap="store.toggleMinimapVisible()"
        />
        <AiDesignChatPanel />
      </div>

      <RightPanel @open-http-config="openHttpConfig" />
    </div>

    <HttpConfigModal v-model:visible="httpModalVisible" :node-id="httpModalNodeId" />
    <ImportGraphModal v-model:visible="importModalVisible" />
    <ExportGraphDrawer v-model:visible="exportDrawerVisible" />
    <FlowNodeContextMenu
        :visible="nodeMenu.visible"
        :x="nodeMenu.x"
        :y="nodeMenu.y"
        @add-to-chat="onAddNodeToChat"
        @delete="onDeleteNodeFromMenu"
    />
    <ProjectSettingDrawer
        v-if="!isTemplateCanvas"
        v-model:visible="projectSettingDrawerVisible"
        v-model:http-transport="projectHttpTransport"
        :capabilities="capabilities"
        :drawer-title="drawerTitle"
        :forward-available="forwardAvail.available"
        :setting-context="settingContext"
        :setting-form="settingForm"
        :setting-loading="settingLoading"
        :show-http-transport-setting="showHttpTransportSetting"
        :test-project-id="activeTestProjectId"
        @opened="getSettingOnDrawerOpen"
        @refresh-token="handleRefreshToken"
        @auth-changed="store.loadProjectAuthConfig"
    />
  </div>
</template>

<script setup>
/**
 * 测试流画布根布局。
 * 负责顶栏、三栏 Grid、VueFlow 挂载，以及子面板无法内聚的共享 CSS 变量与 .btn。
 * 顶栏保存/AI/排版等操作经 useFlowCanvasPermissions 校验项目权限；
 * 项目设置抽屉复用 useProjectSettingDrawer 的 capabilities 控制 Token 与鉴权区。
 */
import { Background } from '@vue-flow/background'
import { VueFlow } from '@vue-flow/core'
import { MiniMap } from '@vue-flow/minimap'
import { markRaw, nextTick, onBeforeUnmount, onMounted, provide, reactive, ref, watch, getCurrentInstance, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import ProjectRunHubEntry from '@/views/project/testProject/components/ProjectRunHubEntry.vue'
import ProjectSettingDrawer from '@/views/project/testProject/components/ProjectSettingDrawer.vue'
import { useProjectSettingDrawer } from '@/views/project/testProject/composables/useProjectSettingDrawer'

import { refreshSavedBaselineIfPristine } from './utils/reconcileFlowDirty'
import { waitDoubleAnimationFrame } from './utils/waitDoubleAnimationFrame'
import { buildCanvasPersistGraph } from './utils/buildCanvasPersistGraph'
import {
  flowDesignPatchHasChanges,
  hydratePatchToStaging,
} from './utils/hydratePatchToStaging'
import { refreshAuthHeaders } from '@/api/project/testFlow'
import { createClientMessageId } from '@/utils/ai/aiChatSession'

import FlowCanvasHelpPopover from './components/FlowCanvasHelpPopover.vue'
import FlowCanvasOverlay from './components/FlowCanvasOverlay.vue'
import AiStagingEdgeFlush from './components/AiStagingEdgeFlush.vue'
import FlowMinimapNode from './components/FlowMinimapNode.vue'
import FlowNodeContextMenu from './components/FlowNodeContextMenu.vue'
import FlowValidationBar from './components/FlowValidationBar.vue'
import ConditionEdge from './edges/ConditionEdge.vue'
import FlowDefaultEdge from './edges/FlowDefaultEdge.vue'
import ExportGraphDrawer from './modals/ExportGraphDrawer.vue'
import HttpConfigModal from './modals/HttpConfigModal.vue'
import ImportGraphModal from './modals/ImportGraphModal.vue'
import LeftPanel from './panels/LeftPanel.vue'
import RightPanel from './panels/RightPanel.vue'
import AiDesignChatPanel from './panels/AiDesignChatPanel.vue'
import { NODE_REGISTRY, getRegisteredNodeTypes } from './constants/nodeRegistry'
import { FLOW_VUE_FLOW_ID } from './constants/flowConfig'
import { useAiDesign } from './composables/useAiDesign'
import { useFlowConnect } from './composables/useFlowConnect'
import { useFlowNodeInternalsRefresh } from './composables/useFlowNodeInternalsRefresh'
import { useFlowDelete } from './composables/useFlowDelete'
import { useFlowHistory } from './composables/useFlowHistory'
import { useFlowKeyboard } from './composables/useFlowKeyboard'
import { useFlowMinimap } from './composables/useFlowMinimap'
import { useFlowNodes } from './composables/useFlowNodes'
import { useFlowScenarioRun } from './composables/useFlowScenarioRun'
import { useRunConfig } from './composables/useRunConfig'
import { useEnsureSelectedRunEntry } from './composables/useEnsureSelectedRunEntry'
import { getPluginUiCatalog } from '@/api/project/pluginHost'
import { resolvePluginBanners } from '@/utils/plugin/bannerPlaceholders'
import { AVAILABILITY_UNKNOWN, availabilityFromKeys, keysFromPaletteNodes } from '@/utils/plugin/paletteUi'
import { usePluginEnvUi } from '@/utils/plugin/pluginEnvUi'
import { useFlowCanvasPermissions } from './composables/useFlowCanvasPermissions'
import { useAiStagingCanvas } from './composables/useAiStagingCanvas'
import { useAiStagingConfirm } from './composables/useAiStagingConfirm'
import { useAiStagingScenario } from './composables/useAiStagingScenario'
import { useFlowTidyLayout } from './composables/useFlowTidyLayout'
import { FLOW_LAYOUT_PRESETS, presetById } from './utils/flowLayoutPreset'
import { useFlowViewport } from './composables/useFlowViewport'
import { useAiStagingStore } from './stores/aiStagingStore'
import { useFlowCanvasStore } from './stores/flowCanvasStore'
import { stagingPendingSaveTooltip } from './utils/promptStagingPendingSave'
import { nodeChangeAffectsPersist } from './utils/nodeChangeAffectsPersist'
import { useExternalGraphSync } from './composables/useExternalGraphSync'
import { useFlowEditLease } from './composables/useFlowEditLease'
import { externalChangeSourceLabel } from './utils/externalGraphSyncState'

import '@vue-flow/core/dist/style.css'
import '@vue-flow/core/dist/theme-default.css'
import '@vue-flow/minimap/dist/style.css'

const props = defineProps({
  isFullscreen: {
    type: Boolean,
    default: false,
  },
  /** 顶栏返回按钮文案 */
  backLabel: {
    type: String,
    default: '返回列表',
  },
})

const emit = defineEmits(['back', 'save', 'toggle-fullscreen'])

const { proxy } = getCurrentInstance()
const route = useRoute()
const router = useRouter()
const store = useFlowCanvasStore()
const backLabel = computed(() => props.backLabel)
const stagingStore = useAiStagingStore()
const stagingPendingCount = computed(() => stagingStore.pendingCount)

/** 画布编辑门禁：模板只读 ∩ 菜单 ∩ capabilities（未加载不放行） */
const {
  canUseAiDesign,
  canEditFlow,
  canExportFlow,
  isTemplateCanvas,
  editDeniedReason,
  aiDeniedReason,
  guardEdit,
} = useFlowCanvasPermissions()

/** 写锁 / SSE 跟地址栏 id，避免 store 滞后握着已删旧流去打 editLease */
const externalSyncTestFlowId = computed(() => String(route.params.testFlowId ?? ''))
const externalSyncProjectId = computed(() =>
  String(route.params.testProjectId ?? store.testProjectId ?? ''),
)
const externalSyncEnabled = computed(() => !isTemplateCanvas.value && !!externalSyncTestFlowId.value)

/** 项目设置抽屉；capabilities 来自 myProjectContext，传给 ProjectSettingDrawer */
const {
  projectSettingDrawerVisible,
  activeTestProjectId,
  settingContext,
  capabilities,
  settingLoading,
  settingForm,
  projectHttpTransport,
  forwardAvail,
  showHttpTransportSetting,
  drawerTitle,
  openProjectSettingById,
  getSettingOnDrawerOpen,
  handleRefreshToken,
} = useProjectSettingDrawer(() => proxy)

const authFormDirty = computed(() => !!projectSettingDrawerVisible.value)
const assetFormDirty = computed(() => store.ui.leftTab === 'params')

// 内容脏占用写锁并心跳续期；仅布局脏或干净时释放；顶栏展示占用状态
const { leaseBadge, pulseRemoteActivity } = useFlowEditLease({
  testFlowId: externalSyncTestFlowId,
  enabled: externalSyncEnabled,
})

const { getActiveScenario, loadProjectEnvs } = useRunConfig()
useEnsureSelectedRunEntry()
/** 当前场景环境已启用插件的顶栏徽章文案列表 */
const pluginBadges = ref([])
/** 当前场景环境已启用插件的顶栏横幅列表（text / tone 等） */
const pluginBanners = ref([])
/** 当前场景环境已启用插件的调色板步骤，供左栏拖入预填 pluginAction */
const pluginPaletteNodes = ref([])
/**
 * 画布上 pluginAction 的可用性：{ loaded, keys }，键形如 pluginId::paletteNodeId。
 * 可编辑画布：只含本环境已启用且兼容宿主的调色板；
 * 模板画布：含已登记且兼容宿主的包调色板（未登记则节点显示不可用）。
 * 未拉到投影（无环境、请求失败）时 loaded=false，节点保持中性。
 */
const pluginActionAvailability = ref(AVAILABILITY_UNKNOWN)

provide('pluginPaletteNodes', pluginPaletteNodes)
provide('pluginActionAvailability', pluginActionAvailability)

const pluginEnvUi = usePluginEnvUi()
/** 每次刷新自增；切环境过快时丢弃旧请求的结果 */
let pluginUiSeq = 0

/**
 * 刷新顶栏徽章/横幅、左栏插件调色板，以及 pluginAction 可用性。
 * 有场景环境 id：取环境 UI 投影（共享缓存），并对横幅文案做占位符替换；
 * 模板且无环境 id：打宿主 UI 目录，只更新可用性。
 */
async function refreshPluginUi() {
  const seq = ++pluginUiSeq
  pluginBadges.value = []
  pluginBanners.value = []
  pluginPaletteNodes.value = []
  pluginActionAvailability.value = AVAILABILITY_UNKNOWN
  const envId = getActiveScenario()?.envId
  try {
    if (envId) {
      const data = await pluginEnvUi.load(envId)
      const banners = await resolvePluginBanners(envId, data.banners)
      if (seq !== pluginUiSeq) return
      pluginBadges.value = data.badges
      pluginBanners.value = banners
      pluginPaletteNodes.value = data.paletteNodes
      if (isTemplateCanvas.value) {
        // 模板：按各登记包的 paletteNodes 算可用性（跳过宿主不兼容包）
        const keys = new Set()
        for (const pkg of data.env) {
          if (pkg?.hostCompatible === false) continue
          for (const k of keysFromPaletteNodes(pkg.paletteNodes)) keys.add(k)
        }
        pluginActionAvailability.value = availabilityFromKeys([...keys])
      } else {
        pluginActionAvailability.value = availabilityFromKeys(keysFromPaletteNodes(data.paletteNodes))
      }
      return
    }
    if (isTemplateCanvas.value) {
      const res = await getPluginUiCatalog()
      if (seq !== pluginUiSeq) return
      const nodes = Array.isArray(res?.data?.paletteNodes) ? res.data.paletteNodes : []
      pluginActionAvailability.value = availabilityFromKeys(keysFromPaletteNodes(nodes))
    }
  } catch {
    if (seq !== pluginUiSeq) return
    pluginBadges.value = []
    pluginBanners.value = []
    pluginPaletteNodes.value = []
    pluginActionAvailability.value = AVAILABILITY_UNKNOWN
  }
}

/** 场景环境、是否模板画布变化，或任一环境插件启停（投影失效）时重新拉取插件 UI */
watch(
  () => [getActiveScenario()?.envId, isTemplateCanvas.value, pluginEnvUi.version.value],
  () => {
    refreshPluginUi()
  },
  { immediate: true },
)

/** 进入画布时预拉环境列表，供顶栏徽章与运行侧读取环境字段 */
onMounted(() => {
  loadProjectEnvs?.()
})

// 订阅外部写入；条幅驱动顶栏「放弃并刷新」
const { externalConflictBanners } = useExternalGraphSync({
  testFlowId: externalSyncTestFlowId,
  testProjectId: externalSyncProjectId,
  enabled: externalSyncEnabled,
  authFormDirty,
  assetFormDirty,
  onGraphWriteActivity: (source) => {
    pulseRemoteActivity(externalChangeSourceLabel(source))
  },
})

const {
  confirmAllPending,
  resumeConfirmAllPending,
  pendingConfirmCount: stagingPendingConfirmCount,
  batchConfirmBusy: stagingBatchBusy,
  batchPausedOnUnitId: stagingBatchPausedOnUnitId,
} = useAiStagingConfirm()
const stagingConfirmAllLabel = computed(() => {
  if (stagingBatchBusy.value) return '确认中…'
  return `确认全部待确认 (${stagingPendingConfirmCount.value})`
})
const stagingConfirmAllTitle = computed(() => {
  if (stagingBatchBusy.value) return '正在串行确认待确认项'
  if (stagingPendingConfirmCount.value === 0) return '当前没有待确认项'
  return `串行确认 ${stagingPendingConfirmCount.value} 项待确认变更`
})
async function handleConfirmAllPending() {
  if (!canEditFlow.value || stagingBatchBusy.value || stagingPendingConfirmCount.value === 0) return
  await confirmAllPending()
}
async function handleResumeConfirmAllPending() {
  if (!canEditFlow.value || stagingBatchBusy.value || !stagingBatchPausedOnUnitId.value) return
  await resumeConfirmAllPending()
}
const { onConnect, onEdgesChange } = useFlowConnect()
const { refreshAllNodeInternals } = useFlowNodeInternalsRefresh()
const { canUndo, undo, pushHistory, commitHistoryResetIfPending } = useFlowHistory()
/**
 * 顶栏排版控件，外观是一颗按钮。
 * 左半显示这条流的排版名称，点击就按该方式重排；右半箭头展开四种方式。
 * 模板画布和无编辑权限时整颗禁用。
 */
const tidySplitEl = ref(null)
const tidyMenuOpen = ref(false)
const { tidyLayout, layoutPresetId } = useFlowTidyLayout()
const tidyLabel = computed(() => presetById(layoutPresetId.value).label)
const tidyMainTip = computed(() => `按「${tidyLabel.value}」重算全部节点坐标并适应视图`)

function runTidy() {
  tidyMenuOpen.value = false
  void tidyLayout()
}

function pickTidyPreset(id) {
  tidyMenuOpen.value = false
  void tidyLayout(id)
}

function onTidyMenuPointerDown(ev) {
  if (!tidyMenuOpen.value) return
  const root = tidySplitEl.value
  if (root && ev.target instanceof Node && root.contains(ev.target)) return
  tidyMenuOpen.value = false
}

onMounted(() => document.addEventListener('pointerdown', onTidyMenuPointerDown))
/** 画布视口控制器，供节点初始化后与 Staging 首次进入时恢复/聚焦视角 */
const viewport = useFlowViewport()
useAiStagingCanvas()
useAiStagingScenario()

/** 用户主动拖移节点时为 true，避免初始化阶段误记入历史 */
const nodeDragActive = ref(false)
/** 本次拖动各节点的起点；位移超过阈值才清拐点、记撤销 */
const dragOrigins = new Map()
const DRAG_MOVE_THRESHOLD = 3
let dragMoved = false
const { handleDrop, handleDragOver } = useFlowNodes()
const { deleteNodeById } = useFlowDelete()
const { queueNodeForChat } = useAiDesign()
const { isScenarioRunActive } = useFlowScenarioRun()
/**
 * 调色板 HTML5 拖入。勿写 `@drop="canEditFlow ? handleDrop : undefined"`：
 * Vue 会把三元式编译成「返回函数引用」而不调用，拖放永远不落点。
 */
function onCanvasDragOver(event) {
  if (!canEditFlow.value) return
  handleDragOver(event)
}

function onCanvasDrop(event) {
  if (!guardEdit('拖入节点')) return
  handleDrop(event)
}

const aiAssistantTitle = computed(() => {
  if (!canUseAiDesign.value) return aiDeniedReason.value || '无法使用 AI 助手'
  if (stagingPendingCount.value > 0) {
    return `打开 AI 设计助手（${stagingPendingCount.value} 项待确认）`
  }
  return '打开 AI 设计助手'
})

const saveButtonTitle = computed(() => {
  if (!canEditFlow.value) {
    return editDeniedReason.value.includes('无法')
      ? editDeniedReason.value
      : `${editDeniedReason.value || '当前无法编辑'}，无法保存`
  }
  if (stagingPendingCount.value > 0) {
    return stagingPendingSaveTooltip(stagingPendingCount.value)
  }
  if (store.dirty) return '有未保存的修改，点击保存（Ctrl+S）'
  return '保存（Ctrl+S）'
})

function handleOpenAiDesign() {
  if (!canUseAiDesign.value) {
    ElMessage.warning(aiDeniedReason.value || '无法使用 AI 助手')
    return
  }
  store.openAiDesignPanel()
}

function handleSave() {
  if (store.loading) return
  if (!guardEdit('保存')) return
  emit('save')
}

const refreshAuthLoading = ref(false)

async function handleRefreshAuthHeaders() {
  if (!guardEdit('清除托管头')) return
  if (!store.testProjectId) {
    ElMessage.warning('缺少项目 id')
    return
  }
  refreshAuthLoading.value = true
  try {
    // 刷新鉴权头：按将落盘预览图（默认 Staging persist 过滤）请求服务端回填
    const graph = buildCanvasPersistGraph()
    const result = await refreshAuthHeaders({
      testProjectId: store.testProjectId,
      graphJson: graph,
    })
    const changed = Number(result.changedCount ?? 0)
    if (changed <= 0 || !flowDesignPatchHasChanges(result.patch)) {
      ElMessage.info(result.message || '当前托管鉴权头已与项目配置一致')
      return
    }
    const pending = await hydratePatchToStaging(result.patch, {
      messageId: createClientMessageId(),
      openAiPanel: true,
    })
    ElMessage.success(result.message || `已生成 ${pending} 项托管头刷新提案`)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '清除托管头失败')
  } finally {
    refreshAuthLoading.value = false
  }
}

const {
  showMinimap,
  minimapNodeColor,
  minimapNodeStrokeColor,
  minimapMaskColor,
  minimapMaskStrokeColor,
  minimapMaskBorderRadius,
  minimapWidth,
  minimapHeight,
  onMinimapNodeClick,
  onMinimapNodeDblClick,
} = useFlowMinimap()

const minimapNodeTypes = getRegisteredNodeTypes()

const nodeMenu = reactive({
  visible: false,
  x: 0,
  y: 0,
  nodeId: '',
})

watch(
  () => nodeMenu.visible,
  (open) => {
    if (open) {
      document.addEventListener('click', closeNodeMenu)
    } else {
      document.removeEventListener('click', closeNodeMenu)
    }
  },
)

onBeforeUnmount(() => {
  document.removeEventListener('click', closeNodeMenu)
  document.removeEventListener('pointerdown', onTidyMenuPointerDown)
})

function closeNodeMenu() {
  nodeMenu.visible = false
}

function onNodeContextMenu({ event, node }) {
  event.preventDefault()
  store.selectItem('node', node.id)
  nodeMenu.nodeId = node.id
  nodeMenu.x = event.clientX
  nodeMenu.y = event.clientY
  nodeMenu.visible = true
}

function onAddNodeToChat() {
  if (!nodeMenu.nodeId) return
  queueNodeForChat(nodeMenu.nodeId)
  closeNodeMenu()
}

function onDeleteNodeFromMenu() {
  if (!nodeMenu.nodeId) return
  deleteNodeById(nodeMenu.nodeId)
  closeNodeMenu()
}

const helpOpen = ref(false)
useFlowKeyboard({ helpOpen, onSave: handleSave })

const nodeTypes = Object.fromEntries(
  // 从注册表生成 VueFlow nodeTypes，避免 Layout 手写每种节点
  Object.entries(NODE_REGISTRY).map(([type, entry]) => [type, markRaw(entry.canvas)]),
)

/** condition 出边与默认边类型；默认边承载 Staging 浮层 */
const edgeTypes = {
  default: markRaw(FlowDefaultEdge),
  condition: markRaw(ConditionEdge),
}

const httpModalVisible = ref(false)
const httpModalNodeId = ref('')
const importModalVisible = ref(false)
const exportDrawerVisible = ref(false)

function openHttpConfig(nodeId) {
  httpModalNodeId.value = nodeId
  httpModalVisible.value = true
}

/** 跳转到当前项目的 API 工作台 */
function openApiWorkspace() {
  const id = store.testProjectId
  if (!id) return
  router.push(`/project/testProject/detail/${id}`)
}

function openProjectSetting() {
  const id = store.testProjectId
  if (!id) return
  openProjectSettingById(id)
}

provide('openHttpConfig', openHttpConfig)

function onNodesChange(changes) {
  if (nodeDragActive.value) {
    for (const change of changes) {
      if (change.type !== 'position' || !change.dragging || !change.position) continue
      if (!dragOrigins.has(change.id) && change.from) {
        dragOrigins.set(change.id, { x: change.from.x, y: change.from.y })
      }
      const origin = dragOrigins.get(change.id)
      if (!origin) continue
      const dx = change.position.x - origin.x
      const dy = change.position.y - origin.y
      if (dx * dx + dy * dy > DRAG_MOVE_THRESHOLD * DRAG_MOVE_THRESHOLD) {
        dragMoved = true
        break
      }
    }
  }
  // 仅坐标/增删才标脏；dimensions、select 等打开画布就会触发，误占写锁会挡住 MCP
  if (nodeChangeAffectsPersist(changes)) {
    store.markDirty()
  }
}

function conditionNodeIds() {
  return store.nodes.filter((n) => n.type === 'condition').map((n) => n.id)
}

/**
 * Vue Flow 节点初始化完成后的收尾：
 * 刷新 handle → 灌入待处理边 → 再刷 condition handle → 恢复视口。
 */
async function onNodesInitialized() {
  commitHistoryResetIfPending()
  store.endCanvasHydration()
  await nextTick()
  await waitDoubleAnimationFrame()
  const condIds = conditionNodeIds()
  refreshAllNodeInternals(condIds.length ? condIds : store.nodes.map((n) => n.id))
  await nextTick()
  await store.ensureEdgesHydrated()
  await waitDoubleAnimationFrame()
  if (condIds.length) {
    refreshAllNodeInternals(condIds)
  }
  await viewport.restoreFromStore()
  await refreshSavedBaselineIfPristine(store)
}

function onNodeClick({ node }) {
  store.selectItem('node', node.id)
}

function onEdgeClick({ edge }) {
  store.selectItem('edge', edge.id)
}

function onNodeDragStart({ node }) {
  nodeDragActive.value = true
  dragMoved = false
  if (node?.position) {
    dragOrigins.set(node.id, { x: node.position.x, y: node.position.y })
  }
}

/** 确实挪动过才记入撤销；点一下高亮不记 */
function onNodeDragStop() {
  if (!nodeDragActive.value) return
  nodeDragActive.value = false
  dragOrigins.clear()
  if (dragMoved) pushHistory()
  dragMoved = false
}

function onPaneClick() {
  closeNodeMenu()
  store.clearSelection()
  if (store.ui.rightMode === 'run') return
  store.ui.rightMode = 'props'
  store.ui.rightOpen = false
}
</script>

<style lang="scss">
@use './styles/flowCanvasTokens.scss' as flow;

/* 画布页 CSS 变量，子组件通过继承使用 */
.flow-canvas-root {
  @include flow.flow-pd-layout-vars;
  --node-font-title: 15px;
  --node-font-body: 12px;
  --node-font-badge: 11px;
  --node-font-mono: 11px;
  --node-chip-radius: 6px;
  --node-chip-pad-y: 3px;
  --node-chip-pad-x: 8px;
  --panel-w: 320px;
  --panel-w-right: 420px;
  --header-h: 48px;
  --node-w: 300px;
  --node-min-h: 108px;
  --node-head-h: 52px;
  --node-cond-w: 340px;
  --node-cond-row-h: 40px;
  --scope-flow-bg: rgba(124, 58, 237, 0.12);
  --scope-flow-fg: #7c3aed;
  --scope-flow-border: rgba(124, 58, 237, 0.25);
  --scope-env-bg: rgba(11, 110, 220, 0.12);
  --scope-env-fg: #0b6edc;
  --scope-env-border: rgba(11, 110, 220, 0.25);
  --scope-asset-bg: rgba(22, 163, 74, 0.12);
  --scope-asset-fg: #16a34a;
  --scope-asset-border: rgba(22, 163, 74, 0.25);
  font-family: "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
  font-size: var(--pd-font-body);
}

/* 根容器纵向占满；侧栏 absolute 相对本容器定位，避免侵入全局页签栏 */
.flow-canvas-layout {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--pd-bg-page);
  color: var(--pd-text);
}

@include flow.flow-pd-buttons-scoped('.flow-canvas-root');

.flow-canvas-root .btn--ai {
  position: relative;
  border-color: color-mix(in srgb, var(--pd-primary) 40%, var(--pd-border-subtle));
  color: var(--pd-primary);
  background: color-mix(in srgb, var(--pd-primary-soft) 50%, #fff);

  &:hover:not(:disabled) {
    background: var(--pd-primary-soft);
    border-color: var(--pd-primary);
  }
}

.flow-canvas-header__ai-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  margin-left: 6px;
  padding: 0 5px;
  border-radius: 999px;
  background: #7c3aed;
  color: #fff;
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
}

.flow-canvas-root .btn--icon {
  width: 32px;
  min-width: 32px;
  height: 32px;
  padding: 0;
  justify-content: center;
  font-size: 15px;
  line-height: 1;
}

.flow-canvas-root .btn.is-path-simulate-stop,
.flow-canvas-root .btn.is-run-replay-stop,
.flow-canvas-root .btn.is-scenario-run-stop {
  /* 停止类按钮统一红色：停止模拟 / 停止回放 / 停止场景跑流 */
  background: #dc2626;
  border-color: #dc2626;
  color: #fff;

  &:hover:not(:disabled) {
    background: #b91c1c;
    border-color: #b91c1c;
  }
}

/* 顶栏：返回、标题、保存 */
.flow-canvas-header {
  height: var(--header-h);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 16px;
  background: linear-gradient(180deg, #fafcff 0%, #f0f6fc 100%);
  border-bottom: 1px solid var(--pd-border-muted);
  box-shadow: 0 1px 0 rgba(255, 255, 255, 0.8) inset;
  flex-shrink: 0;
}

.flow-canvas-header__brand {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.flow-canvas-header__back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 32px;
  padding: 0 10px;
  border: 1px solid color-mix(in srgb, var(--pd-primary) 25%, transparent);
  border-radius: 6px;
  background: var(--pd-primary-soft);
  color: var(--pd-primary);
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  cursor: pointer;
  flex-shrink: 0;
  transition: background 0.15s, border-color 0.15s;

  &:hover {
    background: color-mix(in srgb, var(--pd-primary-soft) 70%, #fff);
    border-color: color-mix(in srgb, var(--pd-primary) 40%, transparent);
  }
}

.flow-canvas-header__back-icon {
  width: 14px;
  height: 14px;
  flex-shrink: 0;
}

.flow-canvas-header__title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.flow-canvas-header__title {
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 标题旁「未保存」徽章：高对比橙色，避免被标题淹没 */
.flow-canvas-header__dirty {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: #9a3412;
  background: #ffedd5;
  border: 1px solid #fdba74;
  box-shadow: 0 0 0 3px rgba(249, 115, 22, 0.12);
}

/* 写锁占用徽章：本页持锁偏青、他人占用偏灰 */
.flow-canvas-header__lease {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.02em;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 徽章 / 横幅共用 tone 色板；缺省 tone 时徽章偏 info、横幅偏 warning */
@mixin plugin-chrome-tones {
  &.is-info {
    color: #1e3a5f;
    background: #eff6ff;
    border-color: #93c5fd;
  }

  &.is-warning {
    color: #92400e;
    background: #fffbeb;
    border-color: #fcd34d;
  }

  &.is-danger {
    color: #991b1b;
    background: #fef2f2;
    border-color: #fca5a5;
  }
}

.flow-canvas-header__plugin-badge {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: #1e3a5f;
  background: #eff6ff;
  border: 1px solid #93c5fd;
  @include plugin-chrome-tones;
}

.flow-canvas-header__plugin-banner {
  flex: 1 1 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  margin: 0 8px 4px;
  border-radius: var(--pd-radius-sm);
  font-size: 12px;
  font-weight: 500;
  color: #92400e;
  background: #fffbeb;
  border: 1px solid #fcd34d;
  @include plugin-chrome-tones;
}

.flow-canvas-header__lease.is-self {
  color: #0f766e;
  background: #ccfbf1;
  border: 1px solid #5eead4;
}

.flow-canvas-header__lease.is-other {
  color: #475569;
  background: #f1f5f9;
  border: 1px solid #cbd5e1;
}

/* 徽章内圆点：缓慢外扩脉冲，吸引注意 */
.flow-canvas-header__dirty-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #ea580c;
  box-shadow: 0 0 0 0 rgba(234, 88, 12, 0.55);
  animation: flow-dirty-pulse 1.4s ease-out infinite;
}

/* 外部落盘冲突条幅 */
.flow-canvas-header__external-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1 1 auto;
  min-width: 0;
  margin: 0 12px;
  padding: 4px 10px;
  border-radius: 6px;
  background: color-mix(in srgb, #0d9488 12%, #fff);
  color: #0f766e;
  font-size: 12px;
  white-space: nowrap;
}

@keyframes flow-dirty-pulse {
  0% {
    box-shadow: 0 0 0 0 rgba(234, 88, 12, 0.55);
  }
  70% {
    box-shadow: 0 0 0 8px rgba(234, 88, 12, 0);
  }
  100% {
    box-shadow: 0 0 0 0 rgba(234, 88, 12, 0);
  }
}

.flow-canvas-header__actions {
  display: flex;
  align-items: center;
  gap: 8px;

  /* 有未保存修改时保存按钮改为橙色强调，并轻微发光 */
  .btn--primary.is-dirty {
    background: #ea580c;
    border-color: #c2410c;
    box-shadow: 0 0 0 3px rgba(234, 88, 12, 0.28);
    animation: flow-save-dirty-glow 1.8s ease-in-out infinite;
  }

  .btn--primary.is-dirty:hover:not(:disabled) {
    background: #c2410c;
    border-color: #9a3412;
  }

  /* 排版控件：一整颗按钮。左半是名称，右半是箭头，中间用一条竖线分开 */
  .tidy-split {
    position: relative;
    display: inline-flex;
    align-items: stretch;
    box-sizing: border-box;
    height: 32px;
    z-index: 30;
    border: 1px solid var(--pd-border-subtle);
    border-radius: 6px;
    background: var(--pd-surface-elevated);
    overflow: visible;

    &.is-disabled {
      opacity: 0.45;
    }

    .el-tooltip__trigger {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      height: 100%;
    }
  }

  .tidy-split__main,
  .tidy-split__more {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    box-sizing: border-box;
    height: 100%;
    margin: 0;
    border: 0;
    background: transparent;
    color: var(--pd-text);
    font-family: inherit;
    font-size: 12px;
    line-height: normal;
    cursor: pointer;

    &:hover:not(:disabled) {
      background: var(--pd-primary-soft);
    }

    &:disabled {
      cursor: not-allowed;
    }
  }

  .tidy-split__main {
    padding: 0 12px;
    border-radius: 5px 0 0 5px;
  }

  .tidy-split__more {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 28px;
    padding: 0;
    border-left: 1px solid var(--pd-border-subtle);
    border-radius: 0 5px 5px 0;
  }

  .tidy-split.is-open .tidy-split__more {
    background: var(--pd-primary-soft);
  }

  .tidy-split__caret {
    width: 0;
    height: 0;
    border-left: 4px solid transparent;
    border-right: 4px solid transparent;
    border-top: 5px solid currentColor;
  }

  .tidy-split__menu {
    position: absolute;
    top: calc(100% + 6px);
    right: 0;
    z-index: 40;
    display: flex;
    flex-direction: column;
    gap: 2px;
    min-width: 132px;
    margin: 0;
    padding: 4px;
    background: #fff;
    border: 1px solid var(--pd-border-subtle);
    border-radius: 6px;
    box-shadow: 0 8px 24px rgba(15, 23, 42, 0.12);
  }

  .tidy-split__item {
    display: block;
    width: 100%;
    margin: 0;
    padding: 7px 10px;
    border: 0;
    border-radius: 4px;
    background: transparent;
    color: var(--pd-text);
    font: inherit;
    font-size: 12px;
    line-height: 1.4;
    text-align: left;
    white-space: nowrap;
    cursor: pointer;

    &:hover,
    &.is-active {
      background: var(--pd-primary-soft);
      color: var(--pd-primary);
    }
  }
}

@keyframes flow-save-dirty-glow {
  0%,
  100% {
    box-shadow: 0 0 0 3px rgba(234, 88, 12, 0.22);
  }
  50% {
    box-shadow: 0 0 0 5px rgba(234, 88, 12, 0.38);
  }
}

.flow-canvas-header__icon-btn {
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  margin: 0;
  padding: 0;
  border: none;
  border-radius: var(--pd-radius-sm, 6px);
  background: transparent;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--pd-primary, #0b6edc);
  transition: background 0.15s ease, color 0.15s ease;

  &:hover {
    background: rgba(11, 110, 220, 0.08);
  }

  &:focus-visible {
    outline: 2px solid color-mix(in srgb, var(--pd-primary, #0b6edc) 45%, transparent);
    outline-offset: 2px;
  }
}

.flow-canvas-header__header-icon {
  width: 18px;
  height: 18px;
  font-size: 18px;
}

/* 左栏 | 画布 | 右栏 三列 Grid，支持侧栏折叠 */
.flow-canvas-app-body,
.app-body {
  display: grid;
  grid-template-columns: var(--panel-w) minmax(0, 1fr) var(--panel-w-right);
  flex: 1;
  min-height: 0;
  overflow: hidden;

  > .flow-panel,
  > .panel,
  > .canvas-wrap {
    height: 100%;
    min-height: 0;
  }

  &.is-left-collapsed {
    grid-template-columns: 0 minmax(0, 1fr) var(--panel-w-right);
  }

  &.is-right-closed {
    grid-template-columns: var(--panel-w) minmax(0, 1fr) 0;
  }

  &.is-left-collapsed.is-right-closed {
    grid-template-columns: 0 minmax(0, 1fr) 0;
  }
}

/* 左右侧栏公共结构：Tab、标题区、内容区 */
.flow-panel,
.panel {
  background: var(--pd-surface);
  border-right: 1px solid var(--pd-border-muted);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-height: 0;
  /* 自包含盒模型，避免再被全局 aside 一类规则注入 padding */
  padding: 0;
  margin: 0;
  line-height: normal;
  border-radius: 0;

  &--left {
    width: var(--panel-w);
    min-width: var(--panel-w);
  }

  &--left,
  &--right,
  &.panel--right {
    /* 左右栏可滚动区域：隐藏滚动条，保留滚轮/触控板滚动 */
    .flow-panel__body--library > .node-palette,
    .flow-panel__body--library > .run-lib,
    .param-lib__list,
    .prop-panel-wrap,
    .run-steps,
    .run-inspector__body {
      scrollbar-width: none;
      -ms-overflow-style: none;

      &::-webkit-scrollbar {
        width: 0;
        height: 0;
      }
    }
  }

  &--right,
  &.panel--right {
    width: var(--panel-w-right);
    min-width: var(--panel-w-right);
    border-right: none;
    border-left: 1px solid var(--pd-border-muted);

    .panel__head,
    .flow-panel__head {
      padding: 8px 8px 6px;
    }
  }

  /* 左栏折叠 / 右栏关闭共用：彻底收起，勿留 padding 残宽 */
  &--left.is-collapsed,
  &--right.is-closed,
  &.panel--right.is-closed {
    width: 0;
    min-width: 0;
    max-width: 0;
    padding: 0;
    margin: 0;
    overflow: hidden;
    border: none;
    visibility: hidden;
    pointer-events: none;
  }
}

.panel-tabs,
.flow-panel-tabs {
  display: flex;
  gap: 0;
  padding: 8px 12px 0;
  border-bottom: 1px solid var(--pd-divider);
  background: var(--pd-gradient-panel-head);
  flex-shrink: 0;
}

.panel-tab,
.flow-panel-tab {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 36px;
  padding: 0 4px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--pd-text-muted);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.2;
  white-space: nowrap;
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

.panel__head,
.flow-panel__head {
  padding: 12px 14px 10px;
  border-bottom: 1px solid var(--pd-divider);
  background: var(--pd-gradient-panel-head);
  flex-shrink: 0;
}

.panel__head-row,
.flow-panel__head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.panel__title,
.flow-panel__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--pd-text);
}

.panel__toggle,
.flow-panel__toggle {
  height: 24px;
  padding: 0 8px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: 6px;
  background: #fff;
  color: var(--pd-text-muted);
  font-size: 11px;
  cursor: pointer;

  &:hover {
    color: var(--pd-text);
    border-color: var(--pd-primary);
    background: var(--pd-primary-soft);
  }
}

.panel__desc,
.flow-panel__desc {
  margin-top: 4px;
  font-size: 11px;
  color: var(--pd-text-muted);
  line-height: 1.5;
}

.panel__body,
.flow-panel__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 12px;

  &--flush {
    padding: 0;
    overflow: hidden;
    display: flex;
    flex-direction: column;
  }

  &--library {
    display: flex;
    flex-direction: column;
    min-height: 0;
    overflow: hidden;
    padding: 4px;

    > .param-lib,
    > .node-palette,
    > .run-lib {
      flex: 1;
      min-height: 0;
    }

    > .node-palette,
    > .run-lib {
      overflow: auto;
    }
  }

  &--right {
    display: flex;
    flex-direction: column;
    min-height: 0;
    overflow: hidden;
    padding: 6px 8px;
  }
}

.prop-panel-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

/* 中间画布容器与左栏折叠后的展开按钮 */
.canvas-wrap {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
  height: 100%;
  background: var(--pd-bg-sunken);
  --ai-dock-w: min(480px, 38vw);
  --ai-canvas-overlap: 0px;

  &.is-ai-dock-open {
    --ai-canvas-overlap: var(--ai-dock-w);
  }

  /* AI 侧栏贴满画布列高度；底栏/小地图 z-index 更高，浮于其上 */
  .ai-design-chat-dock {
    --ai-chat-panel-width: var(--ai-dock-w);
  }
}

.canvas-wrap__viewport {
  flex: 1;
  min-height: 0;
  min-width: 0;
  position: relative;
  overflow: hidden;
}

.left-panel-expand {
  position: absolute;
  top: 12px;
  left: 12px;
  z-index: 21;
  height: 30px;
  padding: 0 12px;
  border: 1px solid var(--pd-border-subtle);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.95);
  color: var(--pd-text);
  font-size: 12px;
  cursor: pointer;
  box-shadow: var(--pd-shadow-card);

  &:hover {
    border-color: var(--pd-primary);
    color: var(--pd-primary);
    background: color-mix(in srgb, var(--pd-primary-soft) 78%, #fff);
  }
}

/* Vue Flow：连线、节点容器、连接锚点 */
.flow-canvas-vue-flow {
  width: 100%;
  height: 100%;
  background: var(--pd-bg-sunken);

  /* 小地图：右下角悬浮卡片，风格对齐底栏 toolbar */
  .vue-flow__panel.vue-flow__minimap.flow-canvas-minimap {
    top: auto !important;
    left: auto !important;
    bottom: 12px !important;
    right: calc(12px + var(--ai-canvas-overlap, 0px)) !important;
    margin: 0 !important;
    transform: none !important;
    z-index: 110;
    padding: 4px;
    background: rgba(255, 255, 255, 0.96);
    border: 1px solid var(--pd-border-subtle);
    border-radius: 10px;
    overflow: hidden;
    box-shadow: var(--pd-shadow-card);
    backdrop-filter: blur(8px);
    pointer-events: auto;

    svg {
      display: block;
      border-radius: 6px;
      background: var(--pd-bg-sunken);
    }

    &.pannable {
      cursor: grab;
    }

    &.dragging {
      cursor: grabbing;
    }
  }

  .vue-flow__edge-path {
    stroke: #7eb0e0;
    stroke-width: 2.5;
  }

  /* 点中节点后，接到它的线用虚线流动。系统要求减少动效时停住 */
  @media (prefers-reduced-motion: reduce) {
    .vue-flow__edge-path {
      animation: none !important;
    }
  }

  .vue-flow__edge.selected .vue-flow__edge-path,
  .vue-flow__edge.selectable:focus .vue-flow__edge-path,
  .vue-flow__edge.selectable:focus-visible .vue-flow__edge-path {
    stroke: var(--pd-primary);
    stroke-width: 4;
  }

  .vue-flow__node {
    padding: 0;
    border: none;
    background: transparent;
    box-shadow: none;
    text-align: left;
  }

  .vue-flow__node-default {
    text-align: left;
  }

  .handle {
    width: 14px;
    height: 14px;
    min-width: 14px;
    min-height: 14px;
    border-radius: 50%;
    background: #fff;
    border: 2px solid var(--pd-border-subtle);
    transition: border-color 0.12s, background 0.12s, box-shadow 0.12s;

    &:hover {
      border-color: var(--pd-primary);
      background: var(--pd-primary-soft);
      box-shadow: 0 0 0 2px color-mix(in srgb, var(--pd-primary) 28%, transparent);
    }
  }
}

/* 虚线 8+6 走完一节。负偏移让虚线从源节点流向目标节点 */
@keyframes qualitest-edge-flow {
  to {
    stroke-dashoffset: -14;
  }
}
</style>
