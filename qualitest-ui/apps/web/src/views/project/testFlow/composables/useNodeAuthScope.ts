/**
 * HTTP 节点鉴权短文案：组合当前项目多端 Profile、节点 requestValue.auth、画布鉴权类错误。
 * 不按节点绑定接口的 path 猜测会走哪一端登录。
 */
import { computed, type MaybeRefOrGetter, toValue } from 'vue'

import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import { useFlowValidation } from './useFlowValidation'
import { readRequestValueAuth, resolveNodeAuthScope } from '../utils/nodeAuthScope'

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
      requestValueAuth: readRequestValueAuth(data),
      projectAuthProfiles: store.projectAuthProfiles,
      authIssues: issues.value,
    })
  })
  const authLabel = computed(() => authScope.value.label || '')
  return { authScope, authLabel }
}
