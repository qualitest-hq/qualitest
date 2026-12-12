<template>
  <div class="http-prop-card">
      <div v-if="node.data.testProjectApiId" class="api-preview">
        <div class="api-preview__row">
          <span :class="methodBadgeClass">{{ httpMethod }}</span>
          <span class="api-preview__path">{{ boundApiPath }}</span>
        </div>
        <div class="api-preview__name">{{ boundApiDisplayName }}</div>
        <div
            v-if="authLabel"
            :class="{ 'http-prop-auth--conflict': authScope.conflict }"
            class="http-prop-auth"
        >
          {{ authLabel }}
          <span v-if="authScope.conflict"> · {{ authScope.conflictReason }}</span>
        </div>
      </div>
      <div v-else class="api-preview is-empty">尚未绑定项目接口</div>
      <div class="http-prop-meta">{{ httpMeta }}</div>
      <p v-if="authLabel && (authLabel.startsWith('项目鉴权') || authLabel === '接口覆盖')" class="field__hint">
          开跑按项目/接口配置注入托管头，不落在节点上；卡片只展示已配置的 mode / 端，不以开跑结果为准。
      </p>
      <ul v-if="nodeHealthIssues.length" class="http-prop-health">
        <li
            v-for="(issue, i) in nodeHealthIssues"
            :key="i"
            :class="issue.level === 'error' ? 'http-prop-health__item--error' : 'http-prop-health__item--warn'"
        >{{ issue.message || issue.code }}</li>
      </ul>
      <button class="btn btn--primary" style="width:100%" type="button" @click="emit('open-http-config', node.id)">
        {{ node.data.testProjectApiId ? '编辑接口与参数' : '选择接口并配置参数' }}
      </button>
      <div class="field__hint">参数声明、响应约定与鉴权配置保存时写回所绑接口；本节点测值与脚本仅存节点</div>
  </div>

  <HttpExecutionPropertySection
      :node="node"
      default-biz-code-mode="inherit"
      status-hint="探活再登录选白名单 200/401，再用 Condition 看 http.status"
      biz-code-hint="先 HTTP 状态、后业务码；无 code 字段或探活节点可选关闭"
  />
</template>

<script setup>
/**
 * 项目 HTTP 节点属性：接口绑定卡片 + 公共 HTTP 执行属性。
 */
import { computed } from 'vue'

import HttpExecutionPropertySection from './HttpExecutionPropertySection.vue'
import { useFlowCanvasStore } from '../../stores/flowCanvasStore'
import { getMethodBadgeClass } from '../../constants/flowConfig'
import { useFlowValidation } from '../../composables/useFlowValidation'
import { issuesForNode } from '../../utils/flowValidationIssues'
import { useNodeAuthScope } from '../../composables/useNodeAuthScope'
import { countHttpParamStats } from '../../utils/httpWorkbenchUtils'
import { findTemplateApiDetail } from '@/views/project/testProjectTemplate/utils/synthesizeTemplateApiTree'

const props = defineProps({
  node: { type: Object, required: true },
})

const emit = defineEmits(['open-http-config'])

const { issues } = useFlowValidation()

const { authScope, authLabel } = useNodeAuthScope(() =>
  props.node ? { id: props.node.id, data: props.node.data } : undefined,
)

/** 当前选中节点上的画布校验问题（含 API 语义；ERROR + WARNING） */
const nodeHealthIssues = computed(() => issuesForNode(issues.value, props.node?.id))

const store = useFlowCanvasStore()

/** 所绑接口的方法和路径。项目节点不存这两项，模板读预制口目录，项目读接口树目录。 */
const boundApi = computed(() => {
  const id = props.node?.data?.testProjectApiId
  if (!id) return null
  if (store.canvasMode === 'template') {
    const api = findTemplateApiDetail(store.templateApiCatalog, id) as Record<string, unknown> | null
    if (!api) return null
    return {
      httpMethod: String(api.httpMethod || ''),
      apiPath: String(api.apiPath || ''),
      apiName: String(api.apiName || ''),
    }
  }
  const row = store.projectApiCatalog.find((item) => item.testProjectApiId === String(id))
  if (!row) return null
  return {
    httpMethod: row.httpMethod,
    apiPath: row.apiPath,
    apiName: row.apiName,
  }
})

const boundApiDisplayName = computed(() => {
  const name = String(boundApi.value?.apiName || '').trim()
  if (name) return name
  const shell = String(props.node?.name || '').trim()
  return shell || '未命名接口'
})

const httpMethod = computed(() => String(boundApi.value?.httpMethod || '—').toUpperCase())

const boundApiPath = computed(() => boundApi.value?.apiPath || '—')

const methodBadgeClass = computed(() => getMethodBadgeClass(httpMethod.value))

const httpMeta = computed(() => {
  if (!props.node?.data?.testProjectApiId) return '点击配置接口与请求参数'
  const stats = countHttpParamStats(props.node.data)
  return `Query ${stats.query} · Path ${stats.path} · Headers ${stats.headers} · Body ${stats.body}`
})
</script>

<style scoped lang="scss">
.http-prop-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.api-preview {
  padding: 10px 12px;
  border-radius: var(--pd-radius-sm);
  border: 1px solid var(--pd-border-subtle);
  background: var(--pd-bg-sunken);

  &.is-empty {
    color: var(--pd-text-muted);
    font-size: 12px;
    text-align: center;
  }
}

.api-preview__row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.api-preview__path {
  font-size: 12px;
  font-family: ui-monospace, Consolas, monospace;
  color: var(--pd-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.api-preview__name {
  margin-top: 6px;
  font-size: 11px;
  color: var(--pd-text-muted);
}

.http-prop-auth {
  margin-top: 6px;
  font-size: 11px;
  color: var(--pd-text-muted);
  line-height: 1.4;
}

.http-prop-auth--conflict {
  color: var(--el-color-danger, #f56c6c);
  font-weight: 600;
}

.http-prop-meta {
  font-size: 11px;
  color: var(--pd-text-muted);
  line-height: 1.5;
}

.http-prop-health {
  /* 属性面板：当前 HTTP 节点的校验问题（ERROR 红 / WARNING 琥珀） */
  margin: 0 0 8px;
  padding-left: 16px;
  font-size: 11px;
  line-height: 1.45;
}

.http-prop-health__item--error {
  color: #b91c1c;
}

.http-prop-health__item--warn {
  color: #a16207;
}

.method-badge {
  flex-shrink: 0;
  min-width: 36px;
  padding: 1px 4px;
  text-align: center;
  font-size: 10px;
  font-weight: 700;
  font-family: ui-monospace, Consolas, monospace;
  line-height: 1.5;
  border-radius: 2px;
  letter-spacing: 0.02em;
  background: var(--pd-bg-sunken);
  color: #606266;
  border: 1px solid var(--pd-border-muted);

  &.is-GET {
    color: #67c23a;
    border-color: #c2e7b0;
    background: #f0f9eb;
  }

  &.is-POST {
    color: #e6a23c;
    border-color: #f5dab1;
    background: #fdf6ec;
  }

  &.is-PUT {
    color: #409eff;
    border-color: #b3d8ff;
    background: #ecf5ff;
  }

  &.is-PATCH {
    color: #909399;
    border-color: #dcdfe6;
    background: #f4f4f5;
  }

  &.is-DELETE {
    color: #f56c6c;
    border-color: #fbc4c4;
    background: #fef0f0;
  }
}
</style>
