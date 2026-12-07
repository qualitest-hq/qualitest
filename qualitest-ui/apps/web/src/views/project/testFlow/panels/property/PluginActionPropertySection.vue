<template>
  <div class="prop-form">
    <div v-if="orphanSummary" class="field">
      <div class="field__banner field__banner--warn">
        插件不可用 · {{ orphanSummary }}
      </div>
      <div class="field__hint">当前环境未启用该步骤；可改选下方已启用能力，或到环境管理启用对应插件。</div>
    </div>

    <div class="field">
      <label>插件能力</label>
      <select :value="selectedKey" @change="onPaletteNodeChange">
        <option v-if="!options.length" value="" disabled>
          {{ emptyOptionLabel }}
        </option>
        <option v-if="orphanSummary && options.length" value="" disabled>
          当前步骤不可用，请改选
        </option>
        <option
          v-for="opt in options"
          :key="opt.key"
          :value="opt.key"
        >
          {{ opt.label }}
        </option>
      </select>
      <div class="field__hint">来自当前环境已启用插件的调色板步骤；切换后写入 pluginId / paletteNodeId / capability</div>
    </div>

    <div v-if="argsSchema" class="field">
      <label>能力参数</label>
      <PluginSchemaForm
        :schema="argsSchema"
        :model-value="configObject"
        @update:model-value="onConfigForm"
      />
      <div class="field__hint">按插件调色板步骤的参数 schema 填写</div>
    </div>
    <div v-else-if="matched" class="field">
      <div class="field__hint">此步骤无需参数</div>
    </div>

    <AlwaysRunPropertySection :node="node" />
  </div>
</template>

<script setup>
/**
 * 插件动作节点属性面板。
 * 只从已启用调色板步骤中选择（按 pluginId::paletteNodeId 定位，写入 pluginId / paletteNodeId / capability）；
 * 步骤声明了 argsSchema 时用表单编辑 config，否则为无参数步骤，不提供手填 JSON。
 * 失效步骤：与卡片同一判定给出不可用提示，可改选其它已启用步骤。
 */
import { computed, inject, ref, unref } from 'vue';
import { useFlowNodes } from '../../composables/useFlowNodes';
import AlwaysRunPropertySection from './AlwaysRunPropertySection.vue';
import PluginSchemaForm from '@/views/project/testProject/components/PluginSchemaForm.vue';
import {
  AVAILABILITY_UNKNOWN,
  availabilityKey,
  findPaletteNode,
  isPluginActionUnavailable,
  pluginActionSummary,
  pluginPaletteToNodeOverride,
  resolveArgsSchema,
} from '@/utils/plugin/paletteUi';
import { useRunConfig } from '../../composables/useRunConfig';

const props = defineProps({
  /** 当前选中的插件动作节点 */
  node: { type: Object, required: true },
});

const { patchNodeData, patchNodeName } = useFlowNodes();
const { getActiveScenario } = useRunConfig();

/** 布局注入的已启用调色板步骤（含 argsSchema） */
const pluginPaletteNodes = inject('pluginPaletteNodes', ref([]));
/** 布局注入的可用性：与卡片共用 */
const pluginActionAvailability = inject('pluginActionAvailability', AVAILABILITY_UNKNOWN);

/** 下拉选项：key = pluginId::paletteNodeId */
const options = computed(() => {
  const list = unref(pluginPaletteNodes) || [];
  return list.map((n) => {
    const override = pluginPaletteToNodeOverride(n);
    const key = availabilityKey(override.pluginId, override.paletteNodeId);
    if (!key) return null;
    return {
      key,
      override,
      label: `${override.name}（${pluginActionSummary(override)}）`,
    };
  }).filter(Boolean);
});

/** 当前节点匹配到的启用步骤 */
const matched = computed(() =>
  findPaletteNode(unref(pluginPaletteNodes), props.node.data),
);

const selectedKey = computed(() => {
  if (!matched.value) return '';
  return availabilityKey(matched.value.pluginId, matched.value.id);
});

/** 不可用时的只读摘要（判定与卡片一致；投影未拉到时不提示） */
const orphanSummary = computed(() => {
  if (!isPluginActionUnavailable(unref(pluginActionAvailability), props.node.data)) return '';
  return pluginActionSummary(props.node.data) || '未知步骤';
});

const emptyOptionLabel = computed(() => {
  if (!getActiveScenario()?.envId) {
    return '请先选择场景环境';
  }
  return '当前环境无已启用调色板步骤';
});

/** 匹配调色板 argsSchema；null 表示无参数步骤 */
const argsSchema = computed(() => resolveArgsSchema(unref(pluginPaletteNodes), props.node.data));

/** 供 schema 表单绑定的 config 对象 */
const configObject = computed(() => {
  const c = props.node.data?.config;
  return c && typeof c === 'object' && !Array.isArray(c) ? c : {};
});

/** 选择步骤：写入三元组，清空 config，同步展示名 */
function onPaletteNodeChange(e) {
  const key = String(e.target.value || '');
  const opt = options.value.find((o) => o.key === key);
  if (!opt) return;
  const { name, ...data } = opt.override;
  patchNodeData(props.node.id, data);
  if (name) patchNodeName(props.node.id, name);
}

/** schema 表单变更：整份 config 对象写回 */
function onConfigForm(next) {
  patchNodeData(props.node.id, {
    config: next && typeof next === 'object' ? next : {},
  });
}
</script>

<style scoped lang="scss">
@use '../../styles/propPanel.scss' as prop;
@include prop.flow-prop-panel-root;

.field__banner--warn {
  color: #92400e;
  background: #fffbeb;
  border: 1px solid #fcd34d;
}
</style>
