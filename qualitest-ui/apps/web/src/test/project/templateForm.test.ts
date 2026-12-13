/**
 * 测谁：项目模板表单工具（templateForm.js）——解析、端鉴权块、预制接口 / 素材 / 提示词校验、登录骨架、提交组装。
 * 边界：纯函数，无 UI / HTTP；契约以「authProfiles 可多端 + requestValue.auth + templateAssets{key}」为准。
 * 单跑：pnpm test templateForm
 */
import { describe, expect, it } from 'vitest'

import { buildLoginApi, buildTemplateRow } from '@/test/project/helpers/buildTemplateRow'
import {
  apisToPreviewRows,
  authProfilesToForm,
  buildLoginGraphJson,
  emptyPrefabricatedApi,
  emptyPrefabFlow,
  emptyPrefabPrompt,
  emptyTemplateForm,
  formatPathPrefixHint,
  formatPathPrefixSummary,
  formToAuthProfiles,
  formToPayload,
  parseApis,
  replaceApiAtIndex,
  resolveApiMethod,
  setApiMethod,
  syncMethodFromRequestConfig,
  templateToForm,
  validateApis,
  validateAssets,
  validateEnvs,
  validatePrompts,
  validateTemplateGraphApiBindings,
} from '@/views/project/testProjectTemplate/utils/templateForm'
import { synthesizeTemplateApiCatalog } from '@/views/project/testProjectTemplate/utils/synthesizeTemplateApiTree'

describe('parseApis', () => {
  it('解析 JSON 字符串为对象数组', () => {
    // 前提：库列 template_apis 为 JSON 字符串
    const raw = JSON.stringify([buildLoginApi()])

    const list = parseApis(raw)

    // 期望：得到非空数组且字段可读
    expect(list).toHaveLength(1)
    expect(list[0].apiName).toBe('登录')
    expect(list[0].apiPath).toBe('/login')
  })
})

describe('emptyPrefabricatedApi', () => {
  it('默认 POST 且 requestValue.auth.mode=none，带合成 id', () => {
    // 前提：新建预制接口
    const api = emptyPrefabricatedApi()

    // 期望：登录口常用默认值 + 雪花 id；鉴权在 requestValue.auth；导入保护默认关
    expect(resolveApiMethod(api)).toBe('POST')
    expect(api.requestValue.auth).toEqual({ mode: 'none' })
    expect(api.requestConfig.body.mode).toBe('json')
    expect(api.testProjectApiId).toMatch(/^\d+$/)
    expect(api.syncProtected).toBe(0)
  })
})

describe('method 双向同步', () => {
  it.each([
    {
      title: '表单改 method 写入 requestConfig',
      run: () => setApiMethod(emptyPrefabricatedApi(), 'GET'),
      expected: 'GET',
    },
    {
      title: '请求 JSON 含 method 时回写 api',
      run: () => {
        const api = emptyPrefabricatedApi()
        return syncMethodFromRequestConfig(api, { ...api.requestConfig, method: 'PUT' })
      },
      expected: 'PUT',
    },
  ])('$title', ({ run, expected }) => {
    // 前提：见 title
    const next = run()

    // 期望：表格可读 method 与 requestConfig 一致
    expect(resolveApiMethod(next)).toBe(expected)
  })
})

describe('replaceApiAtIndex', () => {
  it('原始 JSON 合法时替换当前行', () => {
    // 前提：一条预制口
    const apis = [{ apiName: '旧', apiPath: '/old', requestConfig: { method: 'GET' } }]
    const nextApi = { apiName: '新', apiPath: '/new', requestConfig: { method: 'POST' } }

    const list = replaceApiAtIndex(apis, 0, nextApi)

    // 期望：下标 0 被整条替换
    expect(list[0].apiName).toBe('新')
    expect(resolveApiMethod(list[0])).toBe('POST')
  })

  it('越界或非对象时抛错', () => {
    // 前提：非法下标或 raw 非对象
    const apis = [buildLoginApi()]

    // 期望：可读错误
    expect(() => replaceApiAtIndex(apis, 2, buildLoginApi())).toThrow('接口索引无效')
    expect(() => replaceApiAtIndex(apis, 0, [])).toThrow('预制接口须为 JSON 对象')
  })
})

describe('端鉴权块 authProfiles ↔ 表单', () => {
  it('库列单项解析为表单行：路径前缀多行、托管头、业务响应约定四字段', () => {
    // 前提：模板 authProfiles 含完整一条端配置
    const raw = JSON.stringify([
      {
        name: '管理端',
        match: { pathPrefix: ['/system/', '/monitor/'] },
        headerName: 'Authorization',
        headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
        responseConvention: { codePath: 'code', successValues: [200, 'SUCCESS'], messagePath: 'msg', dataPath: 'data' },
      },
    ])

    const rows = authProfilesToForm(raw)

    // 期望：字段一一落到首行
    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({
      name: '管理端',
      pathPrefixText: '/system/\n/monitor/',
      headerName: 'Authorization',
      headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
      codePath: 'code',
      successValuesText: '200,SUCCESS',
      messagePath: 'msg',
      dataPath: 'data',
    })
  })

  it('空列（null / []）给一行缺省表单', () => {
    // 前提：老模板 authProfiles 为空
    const rows = authProfilesToForm('[]')

    // 期望：恰好一行；路径前缀与托管头为空，业务响应约定带缺省 code/200/msg/data
    expect(rows).toHaveLength(1)
    expect(rows[0].pathPrefixText).toBe('')
    expect(rows[0].headerName).toBe('')
    expect(rows[0].codePath).toBe('code')
    expect(rows[0].successValuesText).toBe('200')
  })

  it('单端表单写出 1 条，端名称缺省取模板名，托管头留空时不写', () => {
    // 前提：端名称留空、托管头留空，只填了路径前缀
    const rows = authProfilesToForm(null)
    rows[0].pathPrefixText = '/api/'

    const list = formToAuthProfiles(rows, '商城客户端')

    // 期望：一条；name 取模板名；无 headerName；responseConvention 始终写出
    expect(list).toHaveLength(1)
    expect(list[0]).toEqual({
      name: '商城客户端',
      match: { pathPrefix: ['/api/'] },
      responseConvention: { codePath: 'code', successValues: [200], messagePath: 'msg', dataPath: 'data' },
    })
  })

  it('多端写出两条且须各有端名称', () => {
    // 前提：两行都填了 name 与托管头
    const rows = [
      {
        ...authProfilesToForm(null)[0],
        name: '管理端 Bearer',
        pathPrefixText: '/system/',
        headerName: 'Authorization',
        headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
      },
      {
        ...authProfilesToForm(null)[0],
        name: '客户端 Bearer',
        pathPrefixText: '/api/',
        headerName: 'Authorization',
        headerValueTemplate: 'Bearer {{asset.clientAuth.token}}',
      },
    ]

    const list = formToAuthProfiles(rows, '商城双端 Bearer')

    expect(list).toHaveLength(2)
    expect(list[0].name).toBe('管理端 Bearer')
    expect(list[1].name).toBe('客户端 Bearer')
    expect(() => formToAuthProfiles([
      { ...rows[0], name: '' },
      rows[1],
    ], 't')).toThrow('多端时每条须填写端名称')
  })

  it('凭证捷径 credential 原样往返', () => {
    // 前提：库里端配置带 credential（表单不编辑）
    const raw = [{ name: 'x', credential: { assetKey: 'adminAuth', field: 'token' } }]

    const list = formToAuthProfiles(authProfilesToForm(raw), 'x')

    // 期望：提交时 credential 原样带回
    expect(list[0].credential).toEqual({ assetKey: 'adminAuth', field: 'token' })
  })

  it.each([
    { title: '路径前缀单独 / 报错', patch: { pathPrefixText: '/' }, error: '路径前缀禁止使用 "/"' },
    {
      title: '只填托管头名称不填值模板报错',
      patch: { headerName: 'Authorization' },
      error: '托管头名称与托管头值模板须同时填写或同时留空',
    },
  ])('$title', ({ patch, error }) => {
    // 前提：见 title
    const rows = authProfilesToForm(null)
    Object.assign(rows[0], patch)

    // 期望：提交前抛可读错误
    expect(() => formToAuthProfiles(rows, 't')).toThrow(error)
  })

  it('列表摘要与勾选副标题汇总全部端 pathPrefix', () => {
    // 前提：模板行 authProfiles 为 JSON 字符串（可多端）
    const raw = '[{"match":{"pathPrefix":["/api/","/app/"]}},{"match":{"pathPrefix":["/system/"]}}]'

    // 期望：摘要用顿号拼接去重保序；副标题加「匹配」；空列给占位
    expect(formatPathPrefixSummary(raw)).toBe('/api/、/app/、/system/')
    expect(formatPathPrefixHint(raw)).toBe('匹配 /api/、/app/、/system/')
    expect(formatPathPrefixSummary(null)).toBe('—')
    expect(formatPathPrefixHint('[]')).toBe('')
  })
})

describe('validateApis', () => {
  it('空数组拒绝提交', () => {
    // 前提：未配置任何预制口
    // 期望：可读错误
    expect(() => validateApis([])).toThrow('预制接口须为非空数组')
  })

  it('缺 requestValue.auth.mode 报错', () => {
    // 前提：预制口没选请求鉴权
    const api = { ...buildLoginApi(), requestValue: {} }

    // 期望：要求选择免登 / 跟随端鉴权 / 自定义鉴权头
    expect(() => validateApis([api])).toThrow('须选择请求鉴权')
  })

  it('只读不发号：缺 id 的行原样带出', () => {
    // 前提：一条无 testProjectApiId 的合法预制口
    const api = { apiName: '登录', apiPath: '/login', requestValue: { auth: { mode: 'none' } } }

    const list = validateApis([api])

    // 期望：校验不补合成 id（id 只在打开表单时补发）
    expect(list[0].testProjectApiId).toBeUndefined()
  })
})

describe('apisToPreviewRows', () => {
  it('鉴权标签读 requestValue.auth.mode，缺省显示「未设置」', () => {
    // 前提：三条预制口分别为 inherit / override / 未设置
    const rows = apisToPreviewRows([
      { apiPath: '/a', requestValue: { auth: { mode: 'inherit' } } },
      { apiPath: '/b', requestValue: '{"auth":{"mode":"override"}}' },
      { apiPath: '/c' },
    ])

    // 期望：中文短标签
    expect(rows.map((r) => r.authModeLabel)).toEqual(['跟随端鉴权', '自定义鉴权头', '未设置'])
  })
})

describe('validateAssets', () => {
  it('按 key 规范化，JSON 文本 value 解析为对象，丢掉无 key 残行', () => {
    // 前提：一条对象素材（JSON 文本）、一条残行
    const list = validateAssets([
      { key: 'adminAuth', value: '{"username":"admin"}', remark: '管理员' },
      { key: '', value: 'x' },
    ])

    // 期望：只剩一条 { key, value, remark }
    expect(list).toEqual([{ key: 'adminAuth', value: { username: 'admin' }, remark: '管理员' }])
  })

  it('多余字段只输出 key / value / remark', () => {
    // 前提：行上带非契约字段
    const list = validateAssets([{ key: 'adminAuth', value: 'x', name: 'n', kind: 'asset' }])

    // 期望：规范化后仅保留三键
    expect(list).toEqual([{ key: 'adminAuth', value: 'x', remark: '' }])
  })
})

describe('buildLoginGraphJson', () => {
  it('组装探活再登录图：HTTP 节点与正式节点同形', () => {
    // 前提：传入登录 / 探活合成 id，默认抽到 asset.adminAuth.token
    const graph = buildLoginGraphJson({
      from: 'body',
      expr: '$.token',
      loginApiId: '2100000000000004101',
      probeApiId: '2100000000000004104',
    })

    // 期望：探活跟随端鉴权 + 白名单 + 业务码关；登录免登 + 2xx + 业务码跟端约定；完整测值桶与执行字段
    const byId = Object.fromEntries(graph.nodes.map((n) => [n.id, n]))
    expect(byId.probe_http.data).toEqual({
      testProjectApiId: '2100000000000004104',
      requestValue: { headers: {}, cookies: {}, query: {}, path: {}, auth: { mode: 'inherit' } },
      preRequestScript: '',
      postRequestScript: '',
      timeoutMs: 30000,
      successCheck: {
        status: { mode: 'whitelist', successValues: [200, 401, 403] },
        bizCode: { mode: 'off' },
      },
      extracts: [],
      extractsOnFailure: 'skip',
      retryUntil: { maxAttempts: 1, intervalMs: 1000 },
    })
    const login = byId.login_http.data
    expect(login.testProjectApiId).toBe('2100000000000004101')
    expect(login.requestValue.auth).toEqual({ mode: 'none' })
    expect(login.requestValue.body).toEqual({
      username: '{{asset.adminAuth.username}}',
      password: '{{asset.adminAuth.password}}',
    })
    expect(login.successCheck).toEqual({ status: { mode: '2xx' }, bizCode: { mode: 'inherit' } })
    expect(login.extracts).toEqual([{ from: 'body', expr: '$.token', name: 'asset.adminAuth.token' }])
    expect(login.apiPath).toBeUndefined()
    expect(login.httpMethod).toBeUndefined()
  })

  it('骨架拓扑与入口不变', () => {
    // 前提：默认参数组装
    const graph = buildLoginGraphJson({ from: 'body', expr: '$.token' })

    // 期望：入口 + 4 条骨架边；有效性 IF 无出边；默认排版
    const byId = Object.fromEntries(graph.nodes.map((n) => [n.id, n]))
    expect(byId.cond_token.type).toBe('condition')
    const aliveIf = byId.cond_alive.data.branches.find((b) => b.id === 'b_alive_if')
    expect(aliveIf?.target).toBeUndefined()
    expect(aliveIf?.conditions).toEqual(
      expect.arrayContaining([
        { left: 'http.status', operator: 'eq', right: '200' },
        { left: 'http.expectedMatch', operator: 'eq', right: 'true' },
      ]),
    )
    expect(graph.edges.length).toBe(5)
    expect(graph.meta.layout).toBe('default')
    const entry = graph.nodes.find((n) => n.type === 'scenario-entry')
    expect(entry?.data?.scenarios?.[0]?.envId).toBe('')
  })

  it('emptyPrefabFlow 不按方法和路径猜绑定，只认显式 id', () => {
    // 前提：未传 loginApiId / probeApiId
    const flow = emptyPrefabFlow()

    // 期望：HTTP 节点不带 testProjectApiId，也不返回 ensuredApis
    const byId = Object.fromEntries(flow.graphJson.nodes.map((n) => [n.id, n]))
    expect(byId.login_http.data.testProjectApiId).toBeUndefined()
    expect(byId.probe_http.data.testProjectApiId).toBeUndefined()
    expect(flow).not.toHaveProperty('ensuredApis')

    // 前提：显式传入 id
    const bound = emptyPrefabFlow({ loginApiId: '2100000000000004101', probeApiId: '2100000000000004104' })
    const boundById = Object.fromEntries(bound.graphJson.nodes.map((n) => [n.id, n]))

    // 期望：按传入 id 绑定
    expect(boundById.login_http.data.testProjectApiId).toBe('2100000000000004101')
    expect(boundById.probe_http.data.testProjectApiId).toBe('2100000000000004104')
  })
})

describe('synthesize / 画布绑定校验', () => {
  it('合成 catalog 读行上 id，缺 id 的行跳过不发号', () => {
    // 前提：两条带 id、一条缺 id
    const { tree, catalog } = synthesizeTemplateApiCatalog([
      { testProjectApiId: '2100000000000004101', apiName: '登录', apiPath: '/login', requestConfig: { method: 'POST' } },
      { testProjectApiId: '2100000000000004104', apiName: '获取用户信息', apiPath: '/getInfo', requestConfig: { method: 'GET' } },
      { apiName: '无 id', apiPath: '/x' },
    ])

    // 期望：catalog 只含两条已有 id；空分组落入「默认分组」
    expect(catalog.map((c) => c.syntheticId)).toEqual(['2100000000000004101', '2100000000000004104'])
    expect(tree[0].groupName).toBe('默认分组')
    expect(tree[0].children[0].testProjectApiId).toBe('2100000000000004101')
  })

  it('硬拦未绑定或 catalog 外合成 id', () => {
    // 前提：未绑定、绑到 catalog 外、正常绑定三种图
    const catalog = [{ syntheticId: '2100000000000004101', api: {} }]
    const unbound = { nodes: [{ id: 'n1', type: 'http', data: {} }] }
    const foreign = { nodes: [{ id: 'n1', type: 'http', data: { testProjectApiId: '2100000000000004999' } }] }
    const ok = { nodes: [{ id: 'n1', type: 'http', data: { testProjectApiId: '2100000000000004101' } }] }

    // 期望：只有正常绑定通过
    expect(validateTemplateGraphApiBindings(unbound, catalog).ok).toBe(false)
    expect(validateTemplateGraphApiBindings(foreign, catalog).ok).toBe(false)
    expect(validateTemplateGraphApiBindings(ok, catalog).ok).toBe(true)
  })
})

describe('emptyTemplateForm', () => {
  it('默认一端鉴权行 + 各预制数组为空', () => {
    // 前提：新增模板
    const form = emptyTemplateForm()

    // 期望：由面板引导新增
    expect(form.authProfiles).toHaveLength(1)
    expect(form.authProfiles[0].pathPrefixText).toBe('')
    expect(form.templateApis).toEqual([])
    expect(form.templateAssets).toEqual([])
    expect(form.templateEnvs).toEqual([])
    expect(form.templateFlows).toEqual([])
    expect(form.templatePrompts).toEqual([])
  })
})

describe('validatePrompts', () => {
  it('丢掉缺 templateTitle / templateContent 的行并补默认 sessionScene', () => {
    // 前提：一条完整、一条正文为空白、一条空白新行
    const list = validatePrompts([
      { templateTitle: 'S01', templateContent: '查车', sortNum: 1 },
      { templateTitle: '空正文', templateContent: '  ' },
      emptyPrefabPrompt(),
    ])

    // 期望：只剩完整行，sessionScene 缺省 test_flow_design
    expect(list).toHaveLength(1)
    expect(list[0]).toMatchObject({
      templateTitle: 'S01',
      templateContent: '查车',
      sessionScene: 'test_flow_design',
      sortNum: 1,
    })
  })

  it('缺 templateTitle / templateContent 的行被过滤', () => {
    // 前提：只有旧形短键、无新键
    const list = validatePrompts([{ title: 'S01', content: '查车' }])

    // 期望：不构成有效提示词行
    expect(list).toEqual([])
  })
})

describe('templateToForm / formToPayload', () => {
  it('round-trip：authProfiles 单项、templateApis、templateAssets 写成 JSON 字符串', () => {
    // 前提：详情含一条登录口与路径前缀 /api/
    const row = buildTemplateRow()

    const form = templateToForm(row)
    const payload = formToPayload(form)

    // 期望：表单行读出路径前缀；提交体含 authProfiles 与 templateAssets
    expect(form.authProfiles[0].pathPrefixText).toBe('/api/')
    expect(form.templateApis).toHaveLength(1)
    expect(payload).toHaveProperty('authProfiles')
    expect(payload).toHaveProperty('templateAssets')
    expect(JSON.parse(payload.authProfiles)).toEqual([
      {
        name: '测试模板',
        match: { pathPrefix: ['/api/'] },
        responseConvention: { codePath: 'code', successValues: [200], messagePath: 'msg', dataPath: 'data' },
      },
    ])
    expect(JSON.parse(payload.templateApis)[0].apiPath).toBe('/login')
    expect(JSON.parse(payload.templateAssets)).toEqual([])
    expect(JSON.parse(payload.templateEnvs)).toEqual([])
    expect(JSON.parse(payload.templateFlows)).toEqual([])
    expect(JSON.parse(payload.templatePrompts)).toEqual([])
    // 雪花 ID 保持字符串，避免 Number 精度丢失
    expect(payload.testProjectTemplateId).toBe('1')
  })

  it('打开表单时为缺 id 的预制口补合成 id（唯一发号处）', () => {
    // 前提：库里预制口缺 testProjectApiId
    const row = buildTemplateRow({ templateApis: [buildLoginApi({ testProjectApiId: undefined })] })

    const form = templateToForm(row)

    // 期望：表单内已有稳定雪花 id
    expect(form.templateApis[0].testProjectApiId).toMatch(/^\d+$/)
  })

  it('round-trip 保留预制提示词新键', () => {
    // 前提：模板含一条完整提示词
    const row = buildTemplateRow({
      templatePrompts: [
        {
          templateTitle: 'S01 购物车',
          templateDescription: '场景 S01',
          templateContent: '已挂子流。查车下单。',
          sessionScene: 'test_flow_design',
          sortNum: 501,
          remark: 'S01',
        },
      ],
    })

    const payload = formToPayload(templateToForm(row))

    // 期望：提交体按 templateTitle / templateDescription / templateContent 写出
    expect(JSON.parse(payload.templatePrompts)[0]).toMatchObject({
      templateTitle: 'S01 购物车',
      templateDescription: '场景 S01',
      templateContent: '已挂子流。查车下单。',
    })
  })

  it('雪花 ID 不以 Number 提交', () => {
    // 前提：克隆模板 ID 超过 MAX_SAFE_INTEGER
    const snowflake = '2091427833602859008'
    const form = templateToForm(buildTemplateRow({ testProjectTemplateId: snowflake }))

    const payload = formToPayload(form)

    // 期望：原样字符串，Number() 会变成错误值
    expect(payload.testProjectTemplateId).toBe(snowflake)
    expect(payload.testProjectTemplateId).not.toBe(String(Number(snowflake)))
  })

  it('round-trip 保留 templateEnvs 名称与 URL', () => {
    // 前提：模板含一个环境
    const row = buildTemplateRow({
      templateEnvs: [
        {
          envName: '默认环境',
          envUrl: 'http://localhost:8801',
          envVariables: [{ key: 'region', remark: '', assets: { region: 'cn' } }],
        },
      ],
    })

    const form = templateToForm(row)
    const payload = formToPayload(form)

    // 期望：名称、URL、变量 key 原样
    expect(form.templateEnvs[0].envUrl).toBe('http://localhost:8801')
    expect(JSON.parse(payload.templateEnvs)[0]).toMatchObject({
      envName: '默认环境',
      envUrl: 'http://localhost:8801',
    })
    expect(JSON.parse(payload.templateEnvs)[0].envVariables[0].key).toBe('region')
  })

  it('validateEnvs 丢掉全空行', () => {
    // 前提：名称、URL、变量都空
    // 期望：被丢弃
    expect(validateEnvs([{ envName: '', envUrl: '', envVariables: [] }])).toEqual([])
  })

  it('路径前缀为 / 时 formToPayload 失败', () => {
    // 前提：预制口合法但端鉴权路径前缀写了 /
    const form = templateToForm(buildTemplateRow())
    form.authProfiles[0].pathPrefixText = '/'

    // 期望：提交前抛错
    expect(() => formToPayload(form)).toThrow('路径前缀禁止使用 "/"')
  })
})
