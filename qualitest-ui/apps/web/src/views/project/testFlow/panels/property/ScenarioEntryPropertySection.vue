<template>
  <div class="prop-form">
    <div class="field entry-run">
      <label>运行</label>
      <div class="entry-run__toolbar">
        <button
            v-if="!isScenarioRunActive"
            :disabled="!canRunFlow || isTemplateCanvas"
            :title="runButtonTitle"
            class="btn btn--primary entry-run__btn"
            type="button"
            @click="onRunScenario"
        >
          ▶ {{ runButtonLabel }}
        </button>
        <button
            v-else
            :disabled="!canRunFlow"
            :title="canRunFlow ? '停止当前跑流' : '当前账号无执行权限，无法停止'"
            class="btn btn--primary entry-run__btn is-scenario-run-stop"
            type="button"
            @click="abortScenarioRun"
        >
          ■ 停止
        </button>
      </div>
      <div class="field__hint">点本场景入口后在此选场景并运行；HTTP / 子流入口不可画布点跑</div>
    </div>

    <EntryDocMarkdownField
      :model-value="node.data?.doc ?? ''"
      :rows="4"
      @update:model-value="onDoc"
    />
    <EntryMaxStepsField :node="node" />
    <ScenarioInSeedHintSection
      :model-value="node.data?.inSeedKeys ?? []"
      @update:model-value="(v) => patchNodeData(node.id, { inSeedKeys: v })"
    />
    <div class="field">
      <label>场景列表</label>
      <div class="field__hint">选中 = 下次运行；点场景名打开右侧编辑环境与 inSeed</div>
      <ul class="entry-scenarios">
        <li
            v-for="sc in scenarios"
            :key="sc.id"
            :class="scenarioCardClasses(sc.id)"
            class="entry-scenarios__item"
        >
          <button type="button" class="entry-scenarios__btn" @click="selectScenario(sc.id)">
            <span class="entry-scenarios__name">{{ sc.name || sc.id }}</span>
            <span class="entry-scenarios__meta">{{ scenarioCardMeta(sc) }}</span>
            <AiStagingScenarioBanner
                v-if="stagingUnitIdForScenario(sc.id)"
                :unit-id="stagingUnitIdForScenario(sc.id)"
            />
          </button>
        </li>
      </ul>
      <button type="button" class="entry-scenarios__add" @click="addScenario">+ 添加场景</button>
    </div>
  </div>
</template>

<script setup>
/**
 * 场景入口节点属性面板。
 * - 运行 / 停止（画布点跑仅场景入口）。
 * - 入口说明、步数上限、inSeedKeys。
 * - 场景列表：点选后右侧改环境与 inSeed；保存写入本入口 data.scenarios。
 * 打开本面板时切到该入口为跑流选中，编辑态场景列表跟本入口 data.scenarios 对齐。
 */
import { computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { nextSnowflakeId } from '@/utils/flow/snowflakeId'
import AiStagingScenarioBanner from '../../components/AiStagingScenarioBanner.vue'
import EntryDocMarkdownField from '../../components/EntryDocMarkdownField.vue'
import EntryMaxStepsField from '../../components/EntryMaxStepsField.vue'
import { useFlowCanvasPermissions } from '../../composables/useFlowCanvasPermissions'
import { useFlowNodes } from '../../composables/useFlowNodes'
import { useFlowScenarioRun } from '../../composables/useFlowScenarioRun'
import { useFlowValidation } from '../../composables/useFlowValidation'
import { useRunConfig } from '../../composables/useRunConfig'
import {
  STAGING_ADD_COLOR,
  STAGING_DELETE_COLOR,
  STAGING_UPDATE_COLOR,
} from '../../constants/stagingTheme'
import { useAiStagingStore } from '../../stores/aiStagingStore'
import { useFlowCanvasStore } from '../../stores/flowCanvasStore'
import { bindScenarioEntry } from '../../utils/stagingGraphInput'
import ScenarioInSeedHintSection from './ScenarioInSeedHintSection.vue'

const props = defineProps({
  node: { type: Object, required: true },
})

const store = useFlowCanvasStore()
const stagingStore = useAiStagingStore()
const { patchNodeData } = useFlowNodes()
const { canRunFlow, isTemplateCanvas } = useFlowCanvasPermissions()
const { isScenarioRunActive, runActiveScenario, abortScenarioRun } = useFlowScenarioRun()
const { errorCount } = useFlowValidation()
const { activeScenarioName, scenarioCardMeta } = useRunConfig()

/** 当前画布运行配置中的场景列表（编辑中；须已绑到本入口） */
const scenarios = computed(() => store.runConfig.scenarios)
const activeScenarioId = computed(() => store.runConfig.activeScenarioId)

const runButtonLabel = computed(() => activeScenarioName.value || '运行场景')

const runButtonTitle = computed(() => {
  if (isTemplateCanvas.value) return '模板画布不支持运行'
  if (!canRunFlow.value) return '当前账号无执行权限，无法运行'
  if (errorCount.value > 0) {
    return `有 ${errorCount.value} 项错误待修复（见左上角校验条），仍可点击尝试运行`
  }
  return `运行场景「${activeScenarioName.value}」`
})

/** 属性面板打开本场景入口时，刷回上一入口并载入本节点场景 */
watch(
  () => props.node?.id,
  (entryId) => {
    if (entryId) bindScenarioEntry(store, entryId)
  },
  { immediate: true },
)

/** 写回入口说明原文 */
function onDoc(doc) {
  patchNodeData(props.node.id, { doc })
}

/** 选中场景并打开右侧场景配置面板 */
function selectScenario(id) {
  store.runConfig.activeScenarioId = id
  store.showScenarioPanel()
}

/** 追加空场景：默认继承首条 envId，inSeed 为空对象 */
function addScenario() {
  const id = nextSnowflakeId()
  const active = scenarios.value[0]
  store.runConfig.scenarios.push({
    id,
    name: `新场景 ${store.runConfig.scenarios.length + 1}`,
    envId: active?.envId ?? '',
    inSeed: {},
    remark: '',
  })
  store.runConfig.activeScenarioId = id
  store.markDirty()
  store.showScenarioPanel()
}

function stagingUnitIdForScenario(scenarioId) {
  return stagingStore.stagingByScenarioId[scenarioId]?.unitId
}

function scenarioCardClasses(scenarioId) {
  const mark = stagingStore.stagingByScenarioId[scenarioId]
  return {
    'is-active': scenarioId === activeScenarioId.value,
    'is-ai-staging-add': mark?.mode === 'add',
    'is-ai-staging-update': mark?.mode === 'update',
    'is-ai-staging-delete': mark?.mode === 'delete',
  }
}

async function onRunScenario() {
  if (isTemplateCanvas.value) {
    ElMessage.warning('模板画布不支持运行')
    return
  }
  if (!canRunFlow.value) {
    ElMessage.warning('当前账号无执行权限，无法运行')
    return
  }
  if (props.node?.id) {
    bindScenarioEntry(store, props.node.id)
  }
  await runActiveScenario()
}
</script>

<style scoped lang="scss">
@use '../../styles/propPanel.scss' as prop;
@include prop.flow-prop-panel-root;

.entry-run__toolbar {
  display: flex;
  gap: 8px;
}

.entry-run__btn {
  flex: 1;
  min-width: 120px;
}

.entry-scenarios {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.entry-scenarios__item {
  border: 1px solid var(--el-border-color, #dcdfe6);
  border-radius: 4px;
  background: #fff;

  &.is-active {
    border-color: var(--el-color-primary, #409eff);
    background: var(--el-color-primary-light-9, #ecf5ff);
  }

  &.is-ai-staging-add {
    border-color: v-bind(STAGING_ADD_COLOR);
  }

  &.is-ai-staging-update {
    border-color: v-bind(STAGING_UPDATE_COLOR);
  }

  &.is-ai-staging-delete {
    border-color: v-bind(STAGING_DELETE_COLOR);
  }
}

.entry-scenarios__btn {
  width: 100%;
  text-align: left;
  padding: 8px;
  border: none;
  background: transparent;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.entry-scenarios__name {
  font-weight: 600;
  font-size: 13px;
}

.entry-scenarios__meta {
  font-size: 12px;
  color: var(--el-text-color-secondary, #909399);
}

.entry-scenarios__add {
  margin-top: 8px;
  border: none;
  background: transparent;
  color: var(--el-color-primary, #409eff);
  cursor: pointer;
  padding: 0;
}
</style>
