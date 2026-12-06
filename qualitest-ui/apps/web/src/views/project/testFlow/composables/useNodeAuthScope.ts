/**
 * HTTP 节点鉴权展示 composable（第 4 期单源）。
 * 展示只跟 store.projectAuthConfig + 节点 apiAuthMode/authProfileId + 画布校验 issues；
 * 托管头清除提案也走同一 projectAuthConfig，不按 apiPath 猜登录。
 */
import { computed, type MaybeRefOrGetter, toValue } from 'vue'

import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import { useFlowValidation } from './useFlowValidation'
import { resolveNodeAuthScope } from '../utils/nodeAuthScope'

/**
 * @param getNode 当前 HTTP 节点（需 id 与 data）
 * @returns authScope 完整鉴权展示结果；authLabel 即 scope.label，空则无标签
 */
export function useNodeAuthScope(
  getNode: MaybeRefOrGetter<{ id?: string; data?: Record<string, unknown> } | undefined>,
) {
  const { issues } = useFlowValidation()
  const store = useFlowCanvasStore()

  const authScope = computed(() => {
    const node = toValue(getNode) || {}
    const data = (node.data || {}) as Record<string, unknown>
    return resolveNodeAuthScope({
      nodeId: node.id != null ? String(node.id) : undefined,
      apiAuthMode: data.apiAuthMode,
      authProfileId: data.authProfileId,
      projectAuthConfig: store.projectAuthConfig,
      authIssues: issues.value,
    })
  })
  const authLabel = computed(() => authScope.value.label || '')
  return { authScope, authLabel }
}
