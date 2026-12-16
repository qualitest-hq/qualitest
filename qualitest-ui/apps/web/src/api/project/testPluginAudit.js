import request from '@/utils/request'

/** 分页查询平台插件审计列表，query 可带种类、范围、插件、环境、能力、成败和时间窗 */
export function listTestPluginAudit(query) {
  return request({
    url: '/project/testPluginAudit/list',
    method: 'get',
    params: query
  })
}

/** 按审计主键取一条详情，含主句、平台记录、CLI 回包、插件说明和原始输出 */
export function getTestPluginAudit(testPluginAuditId) {
  return request({
    url: '/project/testPluginAudit/' + testPluginAuditId,
    method: 'get'
  })
}
