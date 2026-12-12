/**
 * 项目模板 / 预制接口测试夹具。
 * 只构造内存对象，不发 HTTP。
 */

/** 最小登录口预制接口（免登：requestValue.auth.mode=none）。 */
export function buildLoginApi(overrides: Record<string, unknown> = {}) {
  return {
    testProjectApiId: '2100000000000004101',
    apiName: '登录',
    apiPath: '/login',
    apiGroup: '管理端.系统.登录',
    requestConfig: { method: 'POST' },
    requestValue: { auth: { mode: 'none' } },
    ...overrides,
  }
}

/** 已是字符串则原样，否则 JSON.stringify（模拟库列形态）。 */
function asJsonField(value: unknown, fallback: unknown): string {
  const raw = value ?? fallback
  return typeof raw === 'string' ? raw : JSON.stringify(raw)
}

/**
 * 构造模板详情行（给 templateToForm 用）。
 * authProfiles / templateApis / templateAssets / templateEnvs / templateFlows / templatePrompts 写成 JSON 字符串。
 */
export function buildTemplateRow(overrides: Record<string, unknown> = {}) {
  return {
    testProjectTemplateId: 1,
    templateName: '测试模板',
    enableStatus: 1,
    sortNum: 10,
    remark: '',
    builtinStatus: 0,
    ...overrides,
    authProfiles: asJsonField(overrides.authProfiles, [
      { name: '测试模板', match: { pathPrefix: ['/api/'] } },
    ]),
    templateApis: asJsonField(overrides.templateApis, [buildLoginApi()]),
    templateAssets: asJsonField(overrides.templateAssets, []),
    templateEnvs: asJsonField(overrides.templateEnvs, []),
    templateFlows: asJsonField(overrides.templateFlows, []),
    templatePrompts: asJsonField(overrides.templatePrompts, []),
  }
}

/** 管理端 Bearer 风格的项目端配置（authProfiles 单项，不带接口清单）。 */
export function buildAdminBearerProfile(overrides: Record<string, unknown> = {}) {
  return {
    id: 'adminBearer',
    name: '管理端 Bearer',
    headerName: 'Authorization',
    headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
    match: { pathPrefix: ['/system/'] },
    ...overrides,
  }
}
