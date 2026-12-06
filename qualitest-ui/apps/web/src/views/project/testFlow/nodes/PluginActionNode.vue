<template>
  <BaseFlowNode
      :id="id"
      :data="data"
      :selected="selected"
      type="pluginAction"
      :class="{ 'is-plugin-unavailable': unavailable }"
  >
    <div class="flow-node__summary">{{ summary }}</div>
    <div v-if="unavailable" class="plugin-action-unavailable" title="插件未启用或贡献不可用">
      插件不可用
    </div>
  </BaseFlowNode>
</template>

<script setup>
/**
 * 插件动作节点卡片。
 * 摘要展示 pluginId 与 capability；
 * 若已填 pluginId，且不在当前画布注入的可用性键里，则灰显并标「插件不可用」。
 * 可用性键由布局按环境已启用调色板（或模板下已登记包调色板）算出。
 */
import { computed, inject, unref } from 'vue';
import BaseFlowNode from './BaseFlowNode.vue';
import { isPluginActionUnavailable } from '@/utils/plugin/paletteUi';

const props = defineProps({
  /** 节点唯一 id */
  id: { type: String, required: true },
  /** 节点业务数据：pluginId、contributionId、capability、config 等 */
  data: { type: Object, required: true },
  /** 当前节点是否被选中 */
  selected: { type: Boolean, default: false },
});

/** 布局注入的可用性：{ keys: string[] }，键为 pluginId::贡献id 或 pluginId::能力名 */
const pluginActionAvailability = inject('pluginActionAvailability', { keys: [] });

/**
 * 卡片摘要：有插件 id 与能力时显示「id · 能力」；
 * 只有插件 id 时只显示 id；都未配则提示去配置。
 */
const summary = computed(() => {
  const pluginId = String(props.data?.pluginId || '').trim();
  const capability = String(props.data?.capability || '').trim();
  if (pluginId && capability) return `${pluginId} · ${capability}`;
  if (pluginId) return pluginId;
  return '配置插件能力';
});

/** 是否显示「插件不可用」（键规则见 isPluginActionUnavailable） */
const unavailable = computed(() => {
  const avail = unref(pluginActionAvailability) || { keys: [] };
  return isPluginActionUnavailable(avail.keys, props.data);
});
</script>

<style scoped lang="scss">
.plugin-action-unavailable {
  margin-top: 4px;
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 700;
  color: #64748b;
  background: #f1f5f9;
  border: 1px solid #cbd5e1;
}

:deep(.is-plugin-unavailable) {
  opacity: 0.55;
  filter: grayscale(0.35);
}
</style>
