/**
 * 模板预制流画布灌入：从 catalog 同步 HTTP 合成绑定、探活再登录标准排版。
 */
import { parseJsonMaybe } from '../../testProject/utils/projectAuthConfig'

/**
 * 探活再登录骨架坐标。
 * 上排：探活 → 有效性（无出边结束）；左侧起点做凭证判断。
 * 下排：登录居中汇合两条 ELSE。
 */
export const LOGIN_FLOW_NODE_LAYOUT = {
  cond_token: { x: 80, y: 260 },
  probe_http: { x: 480, y: 60 },
  cond_alive: { x: 960, y: 60 },
  login_http: { x: 680, y: 440 },
}

/** 探活再登录骨架打开时的默认视口（略缩小以容纳整图） */
export const LOGIN_FLOW_VIEWPORT = { x: 24, y: 16, zoom: 0.82 }

/** 探活再登录骨架默认边（凭证 IF→探活、ELSE→登录；探活→有效性；有效性 ELSE→登录） */
export const LOGIN_FLOW_EDGES = [
  { id: 'e_token_if', source: 'cond_token', target: 'probe_http' },
  { id: 'e_token_else', source: 'cond_token', target: 'login_http' },
  { id: 'e_probe', source: 'probe_http', target: 'cond_alive' },
  { id: 'e_alive_else', source: 'cond_alive', target: 'login_http' },
]

/** 骨架图 edges 被清空时（草稿损坏）恢复默认拓扑 */
export function recoverLoginFlowEdgesIfMissing(nodes, edges) {
  if (Array.isArray(edges) && edges.length > 0) return edges
  if (!isLoginFlowSkeleton(nodes)) return edges ?? []
  return LOGIN_FLOW_EDGES.map((e) => ({ ...e }))
}

export function isLoginFlowSkeleton(nodes) {
  const ids = new Set((nodes || []).map((n) => n?.id))
  return ids.has('cond_token') && ids.has('probe_http') && ids.has('login_http')
}

function catalogIndex(catalog) {
  const byId = new Map()
  ;(catalog || []).forEach((entry) => {
    const api = entry?.api
    if (!api || typeof api !== 'object') return
    const syntheticId = String(entry.syntheticId ?? api.testProjectApiId ?? '').trim()
    if (syntheticId) byId.set(syntheticId, api)
  })
  return byId
}

/**
 * 把模板画布上的 HTTP 节点和预制口目录对齐：按合成 id 补 apiName。
 * 不按方法和路径猜测绑定。节点上的 httpMethod、apiPath 删掉，方法和路径只留在预制口上。
 * @returns 是否有节点被改写
 */
export function syncTemplateHttpNodesFromCatalog(nodes, catalog) {
  const byId = catalogIndex(catalog)
  if (!byId.size) return false

  let changed = false
  ;(nodes || []).forEach((node) => {
    if (!node || String(node.type || '').toLowerCase() !== 'http') return
    const data = node.data && typeof node.data === 'object' ? node.data : {}
    if (String(data.callMode || 'project').toLowerCase() !== 'project') return

    let nodeChanged = false
    if (data.httpMethod != null || data.apiPath != null) {
      delete data.httpMethod
      delete data.apiPath
      nodeChanged = true
    }
    const rawId = String(data.testProjectApiId ?? '').trim()
    const api = rawId && byId.has(rawId) ? byId.get(rawId) : null
    if (!api) {
      if (nodeChanged) {
        node.data = data
        changed = true
      }
      return
    }

    const syntheticId = String(api.testProjectApiId ?? rawId).trim()
    if (syntheticId && data.testProjectApiId !== syntheticId) {
      data.testProjectApiId = syntheticId
      nodeChanged = true
    }
    const apiName = String(api.apiName || data.apiName || '').trim()
    if (apiName && data.apiName !== apiName) {
      data.apiName = apiName
      nodeChanged = true
    }
    if (apiName && (!node.name || String(node.name).trim() === '' || node.name === 'HTTP')) {
      node.name = apiName
      nodeChanged = true
    }
    if (nodeChanged) {
      node.data = data
      changed = true
    }
  })
  return changed
}

/**
 * 识别探活再登录骨架时应用标准排版（仅改 position）。
 * @returns 是否调整过坐标
 */
export function applyLoginFlowLayoutIfPresent(nodes) {
  let changed = false
  ;(nodes || []).forEach((node) => {
    const pos = LOGIN_FLOW_NODE_LAYOUT[node?.id]
    if (!pos) return
    if (!node.position) {
      node.position = { ...pos }
      changed = true
      return
    }
    if (node.position.x !== pos.x || node.position.y !== pos.y) {
      node.position = { ...pos }
      changed = true
    }
  })
  return changed
}

/** 对 graph 对象做绑定同步、排版 */
export function hydrateTemplateFlowGraph(graph, catalog) {
  const nodes = graph?.nodes
  if (!Array.isArray(nodes)) return false
  let changed = syncTemplateHttpNodesFromCatalog(nodes, catalog)
  changed = applyLoginFlowLayoutIfPresent(nodes) || changed
  return changed
}

/**
 * 模板表单内每条预制流的 graphJson 与 catalog 对齐（打开抽屉 / 写草稿前调用）。
 * @returns {{ flows: object[], changed: boolean }}
 */
export function hydrateTemplateFlowsGraphs(templateFlows, catalog) {
  const list = Array.isArray(templateFlows) ? templateFlows : []
  let changed = false
  const flows = list.map((flow) => {
    if (!flow || typeof flow !== 'object') return flow
    const raw = flow.graphJson
    const graph =
      raw && typeof raw === 'object' && !Array.isArray(raw)
        ? JSON.parse(JSON.stringify(raw))
        : parseJsonMaybe(raw)
    if (!graph || !Array.isArray(graph.nodes)) return flow
    const patched = hydrateTemplateFlowGraph(graph, catalog)
    if (!patched) return flow
    changed = true
    return { ...flow, graphJson: graph }
  })
  return { flows, changed }
}
