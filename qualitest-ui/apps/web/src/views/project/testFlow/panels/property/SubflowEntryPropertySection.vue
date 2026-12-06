<template>
  <div class="prop-form">
    <p class="field__hint entry-run-hint">
      子流入口由父流节点调起；画布点跑仅支持场景入口。
    </p>
    <EntryMaxStepsField :node="node" />
    <EntryDocMarkdownField
      :model-value="node.data?.doc ?? ''"
      :rows="4"
      @update:model-value="(v) => patch({ doc: v })"
    />
    <SubflowInputDeclSection
      :model-value="inputDecl"
      @update:model-value="onInputDecl"
    />
    <FallbackOutJsonField
      :model-value="fallbackOutEdit"
      hint="未走到返回时挂给父流（Run 仍失败）；只填业务对象，引擎会包成 out.body"
      @update:model-value="onFallbackOut"
    />
  </div>
</template>

<script setup>
/**
 * 子流入口节点属性面板。
 * - inputDecl：扁平入参键声明。
 * - fallbackOut：业务兜底对象（无 status/headers）；整次未碰到返回节点时，
 *   引擎收束把它包成 { body: 该对象 } 挂到父流 nodes.<子流节点id>.out，Run 仍记失败。
 */
import { computed } from 'vue'

import { defaultSubflowFallbackOut } from '@/utils/flow/subflowEntryDefaults'
import EntryDocMarkdownField from '../../components/EntryDocMarkdownField.vue'
import EntryMaxStepsField from '../../components/EntryMaxStepsField.vue'
import FallbackOutJsonField from '../../components/FallbackOutJsonField.vue'
import { useFlowNodes } from '../../composables/useFlowNodes'
import SubflowInputDeclSection from './SubflowInputDeclSection.vue'

const props = defineProps({
  node: { type: Object, required: true },
})

const { patchNodeData } = useFlowNodes()

const inputDecl = computed(() =>
  Array.isArray(props.node?.data?.inputDecl) ? props.node.data.inputDecl : [],
)

const fallbackOutEdit = computed(() => {
  const raw = props.node?.data?.fallbackOut
  return raw && typeof raw === 'object' && !Array.isArray(raw)
    ? { ...raw }
    : defaultSubflowFallbackOut()
})

function patch(p) {
  patchNodeData(props.node.id, p)
}

function onInputDecl(v) {
  patch({ inputDecl: v })
}

/** 兜底只落业务对象；空值用默认 code/message */
function onFallbackOut(v) {
  patch({ fallbackOut: v && typeof v === 'object' ? v : defaultSubflowFallbackOut() })
}
</script>

<style scoped lang="scss">
@use '../../styles/propPanel.scss' as prop;
@include prop.flow-prop-panel-root;

.entry-run-hint {
  margin: 0 0 8px;
}
</style>
