/**
 * 测谁：templateCanvasHydrate——模板预制流画布灌入：catalog 绑定同步、探活再登录排版、缺边恢复。
 * 边界：纯函数；只按 testProjectApiId 绑定，不按方法 + 路径猜；不改节点测值（requestValue / successCheck 等）。
 * 单跑：pnpm test templateCanvasHydrate
 */
import { describe, expect, it } from 'vitest'

import { buildLoginGraphJson } from '@/views/project/testProjectTemplate/utils/templateForm'
import {
  applyLoginFlowLayoutIfPresent,
  hydrateTemplateFlowGraph,
  hydrateTemplateFlowsGraphs,
  recoverLoginFlowEdgesIfMissing,
  syncTemplateHttpNodesFromCatalog,
} from '@/views/project/testProjectTemplate/utils/templateCanvasHydrate'

const catalog = [
  {
    syntheticId: '2100000000000004101',
    api: {
      testProjectApiId: '2100000000000004101',
      apiName: '登录',
      apiPath: '/login',
      requestConfig: { method: 'POST' },
    },
  },
  {
    syntheticId: '2100000000000004104',
    api: {
      testProjectApiId: '2100000000000004104',
      apiName: '获取用户信息',
      apiPath: '/getInfo',
      requestConfig: { method: 'GET' },
    },
  },
]

describe('recoverLoginFlowEdgesIfMissing', () => {
  it('骨架图无边时恢复四条默认边', () => {
    // 前提：探活再登录骨架节点齐全但 edges 为空
    const nodes = [{ id: 'cond_token' }, { id: 'probe_http' }, { id: 'login_http' }]

    const edges = recoverLoginFlowEdgesIfMissing(nodes, [])

    // 期望：恢复默认拓扑
    expect(edges.map((e) => e.id)).toEqual(['e_token_if', 'e_token_else', 'e_probe', 'e_alive_else'])
  })
})

describe('syncTemplateHttpNodesFromCatalog', () => {
  it('没有合成 id 时不按方法 + 路径绑定，并删掉节点上的结构副本', () => {
    // 前提：节点只有 httpMethod + apiPath，恰好与 catalog 中登录口一致
    const nodes = [
      { id: 'login_http', type: 'http', name: '登录', data: { httpMethod: 'POST', apiPath: '/login' } },
    ]

    const changed = syncTemplateHttpNodesFromCatalog(nodes, catalog)

    // 期望：仍未绑定；方法与路径副本被删
    expect(changed).toBe(true)
    expect(nodes[0].data.testProjectApiId).toBeUndefined()
    expect(nodes[0].data.httpMethod).toBeUndefined()
    expect(nodes[0].data.apiPath).toBeUndefined()
  })
})

describe('applyLoginFlowLayoutIfPresent', () => {
  it('识别骨架节点 id 时应用加宽坐标', () => {
    // 前提：骨架节点坐标是旧布局
    const nodes = [
      { id: 'probe_http', type: 'http', position: { x: 280, y: 40 }, data: {} },
      { id: 'login_http', type: 'http', position: { x: 520, y: 220 }, data: {} },
    ]

    const changed = applyLoginFlowLayoutIfPresent(nodes)

    // 期望：改到标准坐标
    expect(changed).toBe(true)
    expect(nodes[0].position).toEqual({ x: 480, y: 60 })
    expect(nodes[1].position).toEqual({ x: 680, y: 440 })
  })
})

describe('hydrateTemplateFlowsGraphs', () => {
  it('对 templateFlows 内 graphJson 字符串做绑定与排版', () => {
    // 前提：graphJson 为字符串，节点已有合成 id 且残留方法 / 路径副本
    const flows = [
      {
        flowName: '管理端 Bearer 登录',
        graphJson: JSON.stringify({
          nodes: [
            {
              id: 'probe_http',
              type: 'http',
              position: { x: 280, y: 40 },
              data: { testProjectApiId: '2100000000000004104', httpMethod: 'GET', apiPath: '/getInfo' },
            },
            {
              id: 'login_http',
              type: 'http',
              position: { x: 520, y: 220 },
              data: { testProjectApiId: '2100000000000004101', httpMethod: 'POST', apiPath: '/login' },
            },
          ],
          edges: [],
        }),
      },
    ]

    const { flows: next, changed } = hydrateTemplateFlowsGraphs(flows, catalog)

    // 期望：id 保留、副本删除、坐标标准化
    expect(changed).toBe(true)
    const graph = next[0].graphJson as {
      nodes: Array<{ id: string; data: Record<string, unknown>; position: { x: number; y: number } }>
    }
    const probe = graph.nodes.find((n) => n.id === 'probe_http')
    const login = graph.nodes.find((n) => n.id === 'login_http')
    expect(probe?.data.testProjectApiId).toBe('2100000000000004104')
    expect(probe?.data.apiPath).toBeUndefined()
    expect(login?.data.testProjectApiId).toBe('2100000000000004101')
    expect(login?.data.httpMethod).toBeUndefined()
    expect(probe?.position).toEqual({ x: 480, y: 60 })
    expect(login?.position).toEqual({ x: 680, y: 440 })
  })
})

describe('hydrateTemplateFlowGraph', () => {
  it('已绑定 id 时删掉节点上的 method / path / apiName', () => {
    // 前提：节点已绑定且残留结构副本
    const graph = {
      nodes: [
        {
          id: 'login_http',
          type: 'http',
          name: '登录',
          position: { x: 680, y: 440 },
          data: {
            httpMethod: 'POST',
            apiPath: '/login',
            apiName: '登录',
            testProjectApiId: '2100000000000004101',
          },
        },
      ],
      edges: [],
    }

    // 期望：只留绑定 id
    expect(hydrateTemplateFlowGraph(graph, catalog)).toBe(true)
    expect(graph.nodes[0].data).toEqual({ testProjectApiId: '2100000000000004101' })
  })

  it('正式形登录骨架灌入后节点测值不变', () => {
    // 前提：buildLoginGraphJson 生成的正式形骨架（已在标准坐标、已绑定）
    const graph = buildLoginGraphJson({
      from: 'body',
      expr: '$.token',
      loginApiId: '2100000000000004101',
      probeApiId: '2100000000000004104',
    })
    const before = JSON.parse(JSON.stringify(graph))

    const changed = hydrateTemplateFlowGraph(graph, catalog)

    // 期望：无需改写；requestValue / successCheck 等测值原样
    expect(changed).toBe(false)
    expect(graph).toEqual(before)
  })
})
