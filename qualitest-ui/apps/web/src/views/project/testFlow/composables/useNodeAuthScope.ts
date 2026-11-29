/**
 * HTTP 节点鉴权展示 composable。
 * 从节点 data 读取 apiAuthMode、authProfileId，结合画布里的项目鉴权配置与校验问题，
 * 算出 authScope（含短文案与 conflict）以及给卡片用的 authLabel。
 * 不根据 apiPath 猜测会带哪套登录。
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

/**
 * 历史上曾缓存按 path 推演鉴权的结果；推演已删除后此函数为空操作。
 * 保留导出，避免仍 import 它的测试或旧调用报错。
 */
export function clearNodeAuthApiPathCache() {
  // no-op
}
