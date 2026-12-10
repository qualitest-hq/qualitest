/**
 * 接口配置相关类型。
 * 结构（request/response config）与测值（requestValue / responseValue）分开。
 */

import type { RequestValue } from './requestValue'

/** 接口资产 request_value 列形状（与节点 requestValue 同形）。 */
export type ApiAssetRequestValue = RequestValue

/** 接口资产 response_value 列形状。 */
export interface ApiAssetResponseValue {
  examples?: Record<string, unknown>
}

/** 请求结构：method、参数定义、声明头、body；不含调试 value / example。 */
export interface ApiRequestStructure {
  method?: string
  queryParams?: unknown[]
  pathParams?: unknown[]
  headerParams?: unknown[]
  cookieParams?: unknown[]
  body?: Record<string, unknown>
}

/** 响应结构 */
export interface ApiResponseStructure {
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