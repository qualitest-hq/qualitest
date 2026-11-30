<template>
  <div class="debug-extract-editor">
    <div class="debug-extract-head">
      <span>提取项（{{ modelValue.length }}）</span>
      <el-button link type="primary" @click="addRow">+ 添加</el-button>
    </div>
    <div v-if="!modelValue.length" class="debug-extract-empty">
      从本步骤 HTTP 响应提取变量，写入 flow / env / asset（完整路径）
    </div>
    <div v-for="(row, index) in modelValue" :key="index" class="debug-extract-row">
      <div class="debug-extract-row__toolbar">
        <el-select v-model="row.from" class="debug-extract-from">
          <el-option v-for="o in EXTRACT_FROM_OPTIONS" :key="o.value" :label="o.label" :value="o.value"/>
        </el-select>
        <el-button
            :disabled="modelValue.length <= 1"
            class="debug-extract-del"
            link
            type="danger"
            @click="removeRow(index)"
        >删除
        </el-button>
      </div>
      <el-input
          v-model="row.expr"
          :placeholder="exprPlaceholder(row.from)"
          class="debug-extract-expr"
          clearable
      />
      <div v-if="row.from === 'body' && trialPreview(row.expr)" class="debug-extract-trial">
        {{ trialPreview(row.expr) }}
      </div>
      <div class="debug-extract-row__dest">
        <el-input
            :model-value="pathDisplay(row)"
            clearable
            placeholder="flow.token / env.login.token / asset.adminAuth.token"
            @update:model-value="(v) => onPathInput(row, v)"
        />
        <el-checkbox
            v-if="showPersist(row)"
            v-model="row.persist"
            :true-value="true"
            :false-value="false"
            class="debug-extract-persist"
        >{{ persistLabel(row) }}</el-checkbox>
      </div>
      <p v-if="isBaseUrlPath(row)" class="debug-extract-warn">
        禁止写入 env.baseUrl；请在环境管理中修改 Base URL
      </p>
    </div>
    <p class="debug-extract-hint">
      写入目标填完整路径 flow|env|asset.…（可不带 &#123;&#123; &#125;&#125;）
      · asset / env 可关「回写」仅本 Run 生效
      · body 表达式用 JsonPath（如 $.data.items[0].id）
      <template v-if="!hasTrialBody"> · 选中一次含 HTTP 响应的 Run 后可试算</template>
    </p>
  </div>
</template>

<script setup>
/**
 * HTTP 节点 extracts[] 列表编辑器。
 * 每行：来源 from、表达式 expr、完整写入路径 name（flow|env|asset.…）。
 * 目标为 asset / env 时显示回写开关（persist）；禁止填 env.baseUrl。
 */
import { computed } from 'vue'
import {
  EXTRACT_FROM_OPTIONS,
  emptyExtractTarget,
  extractPathNeedsPersist,
} from '@/utils/flow/extract'
import { isReservedEnvRelativePath } from '@/utils/flow/envVariableKeys'
import { resolveExtractTarget, toDisplayExtractPath } from '@/utils/flow/extractTargetPath'
import { previewExtractExpr } from '@/views/project/testFlow/utils/jsonPathTrial'

const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  /** 为 false 时不自动塞入空行（画布上无提取项显示空态） */
  autoSeedRow: { type: Boolean, default: true },
  /** 最近一次 HTTP 响应 body，用于 body 表达式试算 */
  trialBody: { type: [Object, Array, String, Number, Boolean], default: undefined },
})

const emit = defineEmits(['update:modelValue'])

const hasTrialBody = computed(() => props.trialBody !== undefined && props.trialBody !== null)

/** 路径输入框展示值（规范化完整路径） */
function pathDisplay(row) {
  return toDisplayExtractPath(row)
}

/** 用户改路径：写回 name；asset/env 时若尚未设 persist 则默认 true */
function onPathInput(row, value) {
  const next = String(value ?? '').trim()
  row.name = next
  const resolved = resolveExtractTarget(next)
  if (resolved.scope === 'asset' || resolved.scope === 'env') {
    if (row.persist === undefined) row.persist = true
  }
}

/** 是否显示回写勾选 */
function showPersist(row) {
  return extractPathNeedsPersist(row)
}

/** 回写勾选文案：env → 当前环境；asset → 项目素材 */
function persistLabel(row) {
  const resolved = resolveExtractTarget(row)
  return resolved.scope === 'env' ? '回写当前环境' : '回写项目素材'
}

/** 是否误填了禁止写入的 env.baseUrl */
function isBaseUrlPath(row) {
  const resolved = resolveExtractTarget(row)
  return resolved.scope === 'env' && isReservedEnvRelativePath(resolved.relativePath)
}

function exprPlaceholder(from) {
  if (from === 'body') return '$.data.token / $.data.items[?(@.id==1)]'
  if (from === 'header') return 'X-Request-Id'
  if (from === 'setCookie') return 'JSESSIONID / 会话 Cookie 名'
  if (from === 'status') return '（无需填写）'
  if (from === 'regex') return '正则（暂未支持执行）'
  return ''
}

/** body 表达式试算文案 */
function trialPreview(expr) {
  return previewExtractExpr(props.trialBody, expr)
}

function addRow() {
  emit('update:modelValue', [...props.modelValue, emptyExtractTarget()])
}

function removeRow(index) {
  const next = props.modelValue.slice()
  next.splice(index, 1)
  if (!next.length) {
    emit('update:modelValue', props.autoSeedRow ? [emptyExtractTarget()] : [])
    return
  }
  emit('update:modelValue', next)
}

if (!props.modelValue.length && props.autoSeedRow) {
  emit('update:modelValue', [emptyExtractTarget()])
}
</script>

<style scoped>
.debug-extract-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 4px 0;
}

.debug-extract-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.debug-extract-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
}

.debug-extract-row__toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.debug-extract-from {
  flex: 1;
  min-width: 0;
}

.debug-extract-expr {
  width: 100%;
}

.debug-extract-row__dest {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.debug-extract-del {
  flex-shrink: 0;
  margin-left: auto;
}

.debug-extract-empty,
.debug-extract-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0;
  line-height: 1.45;
}

.debug-extract-warn {
  font-size: 12px;
  color: var(--el-color-danger);
  margin: 0;
}

.debug-extract-trial {
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  color: var(--el-color-primary);
  word-break: break-all;
}
</style>
