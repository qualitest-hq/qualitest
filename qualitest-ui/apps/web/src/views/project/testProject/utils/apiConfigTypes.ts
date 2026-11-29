/**
 * 接口配置相关类型。
 * 结构（request/response config）与测值（testValueConfig / 节点 requestValue）分开。
 */

import type { RequestValue } from './requestValue'

/**
 * 接口资产测值，存在 testValueConfig。
 * request 为四桶；response.examplesById 按响应条目 id 存示例。
 */
export interface ApiTestValueConfig {
  /** 请求测值四桶；removedParams 记录结构已删但仍保留值的参数名 */
  request?: RequestValue & {
    removedParams?: string[]
  }
  response?: {
    examplesById?: Record<string, unknown>
    archivedExamples?: Record<string, unknown>
  }
}

/** 请求结构：method、参数定义、声明头、body；不含调试 value / example。 */
export interface ApiRequestStructure {
  configVersion?: number
  method?: string
  queryParams?: unknown[]
  pathParams?: unknown[]
  declaredHeaders?: unknown[]
  body?: Record<string, unknown>
}

/** 响应结构 */
export interface ApiResponseStructure {
  configVersion?: number
  expectedResponseKind?: 'json' | 'xml' | 'html' | 'any'
  responses?: Array<{
    id?: string
    name?: string
    httpStatus?: number
    contentType?: string
    schema?: unknown
    example?: unknown
  }>
}
