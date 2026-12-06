<template>
  <div class="prop-form">
    <div v-if="orphanSummary" class="field">
      <div class="field__banner field__banner--warn">
        插件不可用 · {{ orphanSummary }}
      </div>
      <div class="field__hint">当前环境未启用该贡献；可改选下方已启用能力，或到环境管理启用对应插件。</div>
    </div>

    <div class="field">
      <label>插件能力</label>
      <select :value="selectedKey" @change="onContributionChange">
        <option v-if="!options.length" value="" disabled>
          {{ emptyOptionLabel }}
        </option>
        <option v-if="orphanSummary && options.length" value="" disabled>
          当前贡献不可用，请改选
        </option>
        <option
          v-for="opt in options"
          :key="opt.key"
          :value="opt.key"
        >
          {{ opt.label }}
        </option>
      </select>
      <div class="field__hint">来自当前环境已启用插件的调色板贡献；切换后写入 pluginId / contributionId / capability</div>
    </div>

    <div v-if="argsSchema" class="field">
      <label>能力参数</label>
      <PluginSchemaForm
        :schema="argsSchema"
        :model-value="configObject"
        @update:model-value="onConfigForm"
      />
      <div class="field__hint">按插件调色板贡献的参数 schema 填写</div>
    </div>
    <div v-else-if="hasContribution" class="field">
      <label>config（JSON）</label>
      <textarea :value="configText" rows="6" @change="onConfig" />
      <div class="field__hint">当前贡献无 argsSchema 时用手改 JSON</div>
    </div>

    <AlwaysRunPropertySection :node="node" />
  </div>
</template>

<script setup>
/**
 * 插件动作节点属性面板。
 * 只从已启用调色板贡献中选择能力（写入 pluginId / contributionId / capability）；
 * 匹配到 argsSchema 时用表单编辑 config，否则用手改 JSON。
 * 孤儿/失效贡献：只读摘要 + 不可用提示，可改选其它已启用贡献；不提供手填三框。
 */
import { computed, inject, ref, unref } from 'vue';
import { useFlowNodes } from '../../composables/useFlowNodes';
import AlwaysRunPropertySection from './AlwaysRunPropertySection.vue';
import PluginSchemaForm from '@/views/project/testProject/components/PluginSchemaForm.vue';
import {
  availabilityKey,
  findPaletteContribution,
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

/** 布局注入的已启用调色板贡献（含 argsSchema） */
const pluginPaletteNodes = inject('pluginPaletteNodes', ref([]));

/** 下拉选项：key = pluginId::contributionId */
const options = computed(() => {
  const list = unref(pluginPaletteNodes) || [];
  return list.map((n) => {
    const override = pluginPaletteToNodeOverride(n);
    const key = availabilityKey(override.pluginId, override.contributionId);
    if (!key) return null;
    const short = override.name;
    return {
      key,
      override,
      label: `${short}（${override.pluginId} · ${override.capability}）`,
    };
  }).filter(Boolean);
});

/** 当前节点是否已匹配到启用贡献 */
const matched = computed(() =>
  findPaletteContribution(unref(pluginPaletteNodes), props.node.data),
);

const selectedKey = computed(() => {
  if (!matched.value) return '';
  return availabilityKey(matched.value.pluginId, matched.value.id);
});

const hasContribution = computed(() => {
  const pluginId = String(props.node.data?.pluginId || '').trim();
  const capability = String(props.node.data?.capability || '').trim();
  return Boolean(pluginId || capability);
});

/** 已填能力但不在启用集时的只读摘要 */
const orphanSummary = computed(() => {
  if (matched.value) return '';
  const pluginId = String(props.node.data?.pluginId || '').trim();
  const capability = String(props.node.data?.capability || '').trim();
  const contributionId = String(props.node.data?.contributionId || '').trim();
  if (!pluginId && !capability) return '';
  if (pluginId && capability) return `${pluginId} · ${capability}`;
  return pluginId || contributionId || capability;
});

const emptyOptionLabel = computed(() => {
  if (!getActiveScenario()?.envId) {
    return '请先选择场景环境';
  }
  return '当前环境无已启用调色板贡献';
});

/** 匹配调色板 argsSchema；无可用 schema 时退回 JSON 编辑 */
const argsSchema = computed(() => resolveArgsSchema(unref(pluginPaletteNodes), props.node.data));

/** 供 schema 表单绑定的 config 对象 */
const configObject = computed(() => {
  const c = props.node.data?.config;
  return c && typeof c === 'object' && !Array.isArray(c) ? c : {};
});

/** 能力参数的格式化 JSON 文本 */
const configText = computed(() => {
  try {
    return JSON.stringify(props.node.data?.config ?? {}, null, 2);
  } catch {
    return '{}';
  }
});

/** 选择贡献：写入三元组，清空 config，同步展示名 */
function onContributionChange(e) {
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

/** 参数文本框变更：解析为 JSON 后写回；非法则忽略 */
function onConfig(e) {
  try {
    patchNodeData(props.node.id, {
      config: JSON.parse(e.target.value || '{}'),
    });
  } catch {
    /* JSON 非法，忽略本次修改 */
  }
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
