<template>
  <BaseFlowNode :id="id" :data="data" :selected="selected" :type="type">
    <div class="flow-node__summary">{{ summaryText }}</div>
  </BaseFlowNode>
</template>

<script setup>
/**
 * 入口节点卡片（场景 / HTTP / 子流）。
 * 场景入口摘要读会话层：当前选中入口跟 runConfig 计数，其它入口读落盘 scenarios。
 */
import { computed } from 'vue'

import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import { formatNodeSummary } from '../utils/nodeDataUtils'
import { formatScenarioEntrySummary } from '../utils/scenarioSession'
import BaseFlowNode from './BaseFlowNode.vue'

const props = defineProps({
  id: { type: String, required: true },
  data: { type: Object, required: true },
  selected: { type: Boolean, default: false },
  type: { type: String, required: true },
})

const store = useFlowCanvasStore()

/** 卡片正文摘要 */
const summaryText = computed(() => {
  if (props.type === 'scenario-entry') {
    return formatScenarioEntrySummary(store, props.id)
  }
  return formatNodeSummary(props.type, props.data ?? {})
})
</script>
