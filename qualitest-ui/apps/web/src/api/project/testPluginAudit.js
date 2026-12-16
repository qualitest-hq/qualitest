import request from '@/utils/request'

// 查询平台插件审计列表
export function listTestPluginAudit(query) {
  return request({
    url: '/project/testPluginAudit/list',
    method: 'get',
    params: query
  })
}

// 查询平台插件审计详细
export function getTestPluginAudit(testPluginAuditId) {
  return request({
    url: '/project/testPluginAudit/' + testPluginAuditId,
    method: 'get'
  })
}

// 新增平台插件审计
export function addTestPluginAudit(data) {
  return request({
    url: '/project/testPluginAudit',
    method: 'post',
    data: data
  })
}

// 修改平台插件审计
export function updateTestPluginAudit(data) {
  return request({
    url: '/project/testPluginAudit',
    method: 'put',
    data: data
  })
}

// 删除平台插件审计
export function delTestPluginAudit(testPluginAuditId) {
  return request({
    url: '/project/testPluginAudit/' + testPluginAuditId,
    method: 'delete'
  })
}
