<template>
  <BaseFlowNode
      :id="id"
      :data="data"
      :selected="selected"
      type="pluginAction"
      :class="{ 'is-plugin-unavailable': unavailable }"
  >
    <div class="flow-node__summary">{{ summary }}</div>
    <div v-if="unavailable" class="plugin-action-unavailable" title="插件未启用或调色板步骤不可用">
      插件不可用
    </div>
  </BaseFlowNode>
</template>

<script setup>
/**
 * 插件动作节点卡片。
 * 摘要展示 pluginId 与 capability；
 * 投影已拉到且 pluginId::paletteNodeId 不在可用集合时，灰显并标「插件不可用」（与属性面板同一判定）。
 * 可用性由布局按环境已启用调色板（或模板下已登记包调色板）算出。
 */
import { computed, inject, unref } from 'vue';
import BaseFlowNode from './BaseFlowNode.vue';
import {
  AVAILABILITY_UNKNOWN,
  isPluginActionUnavailable,
  pluginActionSummary,
} from '@/utils/plugin/paletteUi';

const props = defineProps({
  /** 节点唯一 id */
  id: { type: String, required: true },
  /** 节点业务数据：pluginId、paletteNodeId、capability、config 等 */
  data: { type: Object, required: true },
  /** 当前节点是否被选中 */
  selected: { type: Boolean, default: false },
});

/** 布局注入的可用性：{ loaded, keys }，键为 pluginId::paletteNodeId */
const pluginActionAvailability = inject('pluginActionAvailability', AVAILABILITY_UNKNOWN);

/** 卡片摘要；未配置时提示去配置 */
const summary = computed(() => pluginActionSummary(props.data) || '配置插件能力');

const unavailable = computed(() =>
  isPluginActionUnavailable(unref(pluginActionAvailability), props.data),
);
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
