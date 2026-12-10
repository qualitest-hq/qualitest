<template>
  <BaseFlowNode :id="id" :data="data" :selected="selected" type="http-external">
    <div class="flow-node__req">{{ requestLine }}</div>
    <FlowChipList
        :format-item="formatDest"
        :items="extracts"
        :title-for="chipTitle"
        block-class="flow-node__chip-block"
        more-unit="项"
    />
  </BaseFlowNode>
</template>

<script setup>
/** 外联 HTTP 节点卡片：URL 摘要 + 响应提取 chip（无项目鉴权标签） */
import { computed } from 'vue'

import { filterFilledExtracts } from '@/utils/flow/extract'

import FlowChipList from '../components/ui/FlowChipList.vue'
import BaseFlowNode from './BaseFlowNode.vue'
import { formatExtractTargetDest, formatHttpRequestLine, getExtractChipTitle } from '../utils/nodeDataUtils'

const props = defineProps({
  id: { type: String, required: true },
  data: { type: Object, required: true },
  selected: { type: Boolean, default: false },
})

const requestLine = computed(() => formatHttpRequestLine(props.data, 'http-external'))

const extracts = computed(() => filterFilledExtracts(props.data.extracts || []))

function formatDest(t) {
  return formatExtractTargetDest(t)
}

function chipTitle(t) {
  return getExtractChipTitle(t)
}
</script>