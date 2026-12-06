<template>
  <BaseFlowNode
      ref="baseNodeRef"
      :id="id"
      :data="data"
      :selected="selected"
      class="flow-node--condition"
      hide-source-handle
      type="condition"
  >
    <div class="cond-node__branches">
      <div
          v-for="branch in branches"
          :key="branch.id"
          class="cond-node__row"
      >
        <!-- Handle 与文案拆开，避免进 grid 后包含块变成芯片格 -->
        <div class="cond-node__row-main">
          <div class="cond-node__row-label">{{ branchKindLabel(branch) }}</div>
          <div
              :class="{ 'is-muted': branch.kind === 'else' || isMutedSummary(branch) }"
              class="cond-node__row-expr"
          >
            <template v-if="branch.kind !== 'else' && branchRules(branch).length">
              <div
                  v-for="(rule, ri) in branchRules(branch)"
                  :key="ri"
                  class="cond-node__rule"
              >
                <span v-if="ri > 0" class="cond-node__and">且</span>
                {{ formatCondRule(rule) }}
              </div>
            </template>
            <template v-else>{{ formatBranchSummary(branch) }}</template>
          </div>
        </div>
        <!-- 横向：锚点贴在这一行右侧；未绑 target 时命中即结束本流 -->
        <Handle
            v-if="!vertical"
            :id="`out-${branch.id}`"
            :position="Position.Right"
            class="handle handle--out handle--out-branch"
            type="source"
        />
      </div>
    </div>
    <!-- 纵向：全部分支出边改贴卡片底边，从左到右均分 -->
    <template v-if="vertical" #source-handles>
      <div class="cond-node__bottom-handles">
        <Handle
            v-for="(branch, index) in branches"
            :id="`out-${branch.id}`"
            :key="branch.id"
            :position="Position.Bottom"
            :style="{ left: `${((index + 0.5) / branches.length) * 100}%` }"
            class="handle handle--out handle--out-branch"
            type="source"
        />
      </div>
    </template>
  </BaseFlowNode>
</template>

<script setup>
/**
 * condition 节点画布卡片。
 * 按 branches 渲染 IF/ELIF/ELSE 多行。
 * 横向时每行右侧有出边锚点；纵向时出边锚点改贴卡片底边。未连线即命中后结束本流。
 */
import { Handle, Position } from '@vue-flow/core'
import { computed, ref } from 'vue'

import { useConditionHandleLayout } from '../composables/useConditionHandleLayout'
import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import {
  branchKindLabel,
  formatBranchSummary,
  formatCondRule,
  getConditionBranches,
} from '../utils/conditionUtils'
import BaseFlowNode from './BaseFlowNode.vue'

const props = defineProps({
  id: { type: String, required: true },
  data: { type: Object, required: true },
  selected: { type: Boolean, default: false },
})

const baseNodeRef = ref(null)
const rootEl = computed(() => baseNodeRef.value?.rootEl ?? null)

const canvasStore = useFlowCanvasStore()
const branches = computed(() => getConditionBranches(props.data))
const vertical = computed(() => canvasStore.layoutAxis === 'vertical')

useConditionHandleLayout(props.id, branches, rootEl)

/** IF/ELIF 已配置的比较规则（过滤空 left） */
function branchRules(branch) {
  return (branch.conditions || []).filter((r) => String(r?.left || '').trim())
}

/** 「点击配置条件」用弱样式；「→ 结束」等其它文案保持正常样式 */
function isMutedSummary(branch) {
  return branch.kind !== 'else' && formatBranchSummary(branch) === '点击配置条件'
}
</script>

<style scoped lang="scss">
.cond-node__branches {
  display: flex;
  flex-direction: column;
  gap: 0;
}

.cond-node__row {
  position: relative;
  min-height: var(--node-cond-row-h);
  border-top: 1px solid var(--pd-divider);

  &:first-child {
    border-top: none;
  }
}

.cond-node__row-main {
  display: grid;
  grid-template-columns: 44px 1fr;
  gap: 6px;
  align-items: center;
  min-height: var(--node-cond-row-h);
  padding: 4px 12px;
  box-sizing: border-box;
}

.cond-node__row-label {
  display: flex;
  align-items: center;
  justify-content: center;
  align-self: center;
  min-width: 40px;
  min-height: 22px;
  padding: 4px 6px;
  border-radius: var(--node-chip-radius);
  font-size: var(--node-font-badge);
  font-weight: 700;
  color: var(--node-accent-fg);
  background: var(--node-accent-soft);
  border: 1px solid var(--node-accent-border);
  line-height: 1;
  letter-spacing: 0.04em;
  text-align: center;
  box-sizing: border-box;
}

.cond-node__bottom-handles {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 0;
  pointer-events: none;

  :deep(.handle) {
    pointer-events: all;
  }
}

.cond-node__row-expr {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: var(--node-chip-pad-y) var(--node-chip-pad-x);
  border-radius: var(--node-chip-radius);
  font-size: var(--node-font-mono);
  color: var(--pd-text);
  background: var(--pd-bg-sunken);
  border: 1px solid var(--pd-divider);
  line-height: 1.4;
  word-break: break-word;

  &.is-muted {
    color: var(--pd-text-muted);
    font-style: italic;
    font-family: inherit;
    font-size: var(--node-font-body);
  }
}

.cond-node__rule {
  min-width: 0;
}

.cond-node__and {
  margin-right: 4px;
  color: var(--pd-text-muted);
  font-weight: 600;
  font-family: inherit;
  font-size: var(--node-font-badge);
}
</style>
