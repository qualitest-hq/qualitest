/**
 * 测谁：projectAuthProfiles——项目多端鉴权 auth_profiles 表单 parse / build / validate。
 * 边界：纯函数，无 UI / 持久化层；端上不带接口清单（apis），「缺模板」提示只认后端标记。
 * 单跑：pnpm test projectAuthProfiles   （在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'

import { buildAdminBearerProfile } from '@/test/project/helpers/buildTemplateRow'
import {
  buildAuthProfiles,
  buildAuthProfilesPayload,
  emptyAuthForm,
  emptyProfileRow,
  formatAuthModeLabel,
  parseAuthProfiles,
  parseJsonMaybe,
  parseSuccessValuesText,
  splitPathLines,
  validateAuthForm,
} from '@/views/project/testProject/utils/projectAuthProfiles'

describe('parseAuthProfiles', () => {
  it('解析托管头、asset 占位与路径前缀，表单行不带 apis', () => {
    // 前提：库中一条管理端端配置（裸数组）
    const form = parseAuthProfiles([buildAdminBearerProfile()])

    // 期望：表单行含路径前缀与值模板；没有接口清单字段
    expect(form.profiles).toHaveLength(1)
    expect(form.profiles[0].headerName).toBe('Authorization')
    expect(form.profiles[0].valueTemplate).toBe('Bearer {{asset.adminAuth.token}}')
    expect(form.profiles[0].pathPrefixText).toBe('/system/')
    expect(form.profiles[0]).not.toHaveProperty('apis')
  })

  it('库里残留 apis 也不读进表单，写出时不带 apis', () => {
    // 前提：历史端上还挂着 apis
    const form = parseAuthProfiles([{ ...buildAdminBearerProfile(), apis: [{ apiPath: '/login' }] }])

    const obj = buildAuthProfiles(form)

    // 期望：提交体端上无 apis
    expect(obj[0]).not.toHaveProperty('apis')
  })

  it.each([
    { title: '后端标记 true 时提示缺模板', options: { needsAuthTemplateHint: true }, expected: true },
    { title: '后端未标记时不本地推断', options: {}, expected: false },
  ])('$title', ({ options, expected }) => {
    // 前提：有端配置；是否提示由后端按项目接口数判定
    const form = parseAuthProfiles([buildAdminBearerProfile()], options)

    // 期望：只认 options.needsAuthTemplateHint
    expect(form.needsAuthTemplateHint).toBe(expected)
  })
})

describe('buildAuthProfilesPayload', () => {
  it('round-trip 保留端 ID、托管头与缺省业务响应约定', () => {
    // 前提：完整端配置（值模板用 asset 占位），无 responseConvention
    const form = parseAuthProfiles([{
      id: 'ruoyiBearer',
      name: 'RuoYi Bearer',
      headerName: 'Authorization',
      headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
    }])

    const obj = buildAuthProfiles(form)
    const payload = buildAuthProfilesPayload(form)

    // 期望：写出数组，业务响应约定补缺省四字段
    expect(obj[0].headerValueTemplate).toBe('Bearer {{asset.adminAuth.token}}')
    expect(JSON.parse(payload)[0].id).toBe('ruoyiBearer')
    expect(obj[0].responseConvention).toEqual({
      codePath: 'code',
      successValues: [200],
      messagePath: 'msg',
      dataPath: 'data',
    })
  })

  it('round-trip 保留业务响应约定四字段', () => {
    // 前提：端配置自定义 errno / errmsg / result
    const form = parseAuthProfiles([{
      id: 'clientBearer',
      name: '客户端',
      headerName: 'Authorization',
      headerValueTemplate: 'Bearer {{asset.clientAuth.token}}',
      responseConvention: { codePath: 'errno', successValues: [0, 1], messagePath: 'errmsg', dataPath: 'result' },
    }])

    // 期望：表单四字段与写出对象一致
    expect(form.profiles[0]).toMatchObject({
      codePath: 'errno',
      successValuesText: '0,1',
      messagePath: 'errmsg',
      dataPath: 'result',
    })
    expect(buildAuthProfiles(form)[0].responseConvention).toEqual({
      codePath: 'errno',
      successValues: [0, 1],
      messagePath: 'errmsg',
      dataPath: 'result',
    })
  })

  it.each([
    {
      title: '路径前缀单独 / 报错',
      row: { id: 'bad', pathPrefixText: '/', headerName: 'Authorization', valueTemplate: 'v' },
      error: '端「bad」的路径前缀禁止使用 "/"',
    },
    {
      title: '端 ID 为空报错',
      row: { id: '', headerName: 'Authorization', valueTemplate: 'v' },
      error: '第 1 个端的端 ID 不能为空',
    },
    {
      title: '托管头值模板为空报错',
      row: { id: 'x', headerName: 'Authorization', valueTemplate: '' },
      error: '端「x」须填写托管头名称与托管头值模板',
    },
  ])('$title', ({ row, error }) => {
    // 前提：见 title
    const form = emptyAuthForm()
    form.profiles.push({ ...emptyProfileRow(), ...row })

    // 期望：可读中文校验错误，build 同样抛出
    expect(validateAuthForm(form)).toBe(error)
    expect(() => buildAuthProfiles(form)).toThrow(error)
  })

  it('端 ID 重复报错', () => {
    // 前提：两个端用了同一 ID
    const form = emptyAuthForm()
    const row = { ...emptyProfileRow(), id: 'dup', headerName: 'Authorization', valueTemplate: 'v' }
    form.profiles.push({ ...row }, { ...row })

    // 期望：提示重复
    expect(validateAuthForm(form)).toBe('端 ID 重复: dup')
  })

  it('空端列表返回 null 对象', () => {
    // 前提：无任何端
    // 期望：对象 null，载荷 "[]"
    expect(buildAuthProfiles(emptyAuthForm())).toBeNull()
    expect(buildAuthProfilesPayload(emptyAuthForm())).toBe('[]')
  })
})

describe('parseJsonMaybe / splitPathLines', () => {
  it('解析 JSON 与拆分路径前缀文本', () => {
    // 前提：合法 / 非法 JSON，多行加逗号的路径前缀
    // 期望：非法 JSON 为 null；路径前缀按换行与逗号拆分
    expect(parseJsonMaybe('{"a":1}')).toEqual({ a: 1 })
    expect(parseJsonMaybe('{')).toBeNull()
    expect(splitPathLines('/api/\n/mall/, /system/')).toEqual(['/api/', '/mall/', '/system/'])
  })
})

describe('parseSuccessValuesText', () => {
  it('纯整数仍为 number，字符串成功码保留原文', () => {
    // 前提：逗号分隔的 0、SUCCESS、200
    // 期望：数字保持 number；SUCCESS 为字符串；空串回落 [200]
    expect(parseSuccessValuesText('0, SUCCESS, 200')).toEqual([0, 'SUCCESS', 200])
    expect(parseSuccessValuesText('SUCCESS')).toEqual(['SUCCESS'])
    expect(parseSuccessValuesText('')).toEqual([200])
  })

  it('round-trip 写出字符串 successValues', () => {
    // 前提：业务响应约定成功业务码为 SUCCESS
    const form = parseAuthProfiles([{
      id: 'wx',
      name: '微信',
      headerName: 'X-Unused',
      headerValueTemplate: '1',
      responseConvention: { codePath: 'return_code', successValues: ['SUCCESS'], messagePath: 'return_msg', dataPath: 'data' },
    }])

    // 期望：表单文本 SUCCESS，落盘为 ["SUCCESS"]
    expect(form.profiles[0].successValuesText).toBe('SUCCESS')
    expect(buildAuthProfiles(form)[0].responseConvention.successValues).toEqual(['SUCCESS'])
  })
})

describe('formatAuthModeLabel', () => {
  it('请求鉴权 mode 映射中文短标签，未知值为空串', () => {
    // 前提：三种合法 mode 与一个未知值
    // 期望：免登 / 跟随端鉴权 / 自定义鉴权头；未知不默认成跟随端鉴权
    expect(['none', 'inherit', 'override', 'x'].map(formatAuthModeLabel)).toEqual([
      '免登',
      '跟随端鉴权',
      '自定义鉴权头',
      '',
    ])
  })
})
