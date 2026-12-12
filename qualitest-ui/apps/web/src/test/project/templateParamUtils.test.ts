/**
 * 测谁：templateParamUtils——预制素材 templateAssets（{ key, value, remark }）规范化、与变量条目往返、参数库 / mention 展平、预制环境预览行。
 * 边界：纯函数，无 UI；素材按 key 识别，不再认 kind / name。
 * 单跑：pnpm test templateParamUtils
 */
import { describe, expect, it } from 'vitest'

import {
  entriesToSheetRows,
  sheetRowsToEntries,
} from '@/views/project/testProject/utils/variableEntryUtils'
import {
  normalizeTemplateAssets,
  templateAssetMentionItems,
  templateAssetParamEntries,
  templateAssetsToVariableEntries,
  templateEnvsToEnvParamRows,
  variableEntriesToTemplateAssets,
} from '@/views/project/testProjectTemplate/utils/templateParamUtils'

describe('templateAssets ↔ 变量条目', () => {
  it('object 素材 clientAuth 往返保持字段与备注', () => {
    // 前提：一条 object 型 clientAuth
    const assets = [
      { key: 'clientAuth', value: { mobile: '13800000001', password: 'Test@123456' }, remark: '主测号' },
    ]

    const entries = templateAssetsToVariableEntries(assets)
    const back = variableEntriesToTemplateAssets(sheetRowsToEntries(entriesToSheetRows(entries)))

    // 期望：条目 value 是对象；压回后与原素材一致
    expect(entries[0]).toMatchObject({ key: 'clientAuth', value: { mobile: '13800000001', password: 'Test@123456' } })
    expect(back).toEqual(assets)
  })

  it('扁平行编辑 object 子字段后仍能压回 templateAssets', () => {
    // 前提：sheet 上展开 clientAuth 的两个子字段
    const sheet = entriesToSheetRows(
      templateAssetsToVariableEntries([
        { key: 'clientAuth', value: { mobile: '13800000001', password: 'Test@123456' } },
      ]),
    )
    expect(sheet.some((r) => r.type === 'object')).toBe(true)
    const mobileRow = sheet.find((r) => r.key === 'mobile')
    mobileRow.value = '13900000002'

    const next = variableEntriesToTemplateAssets(sheetRowsToEntries(sheet))

    // 期望：改过的 mobile 写回 value，其它字段不变
    expect(next[0].value.mobile).toBe('13900000002')
    expect(next[0].value.password).toBe('Test@123456')
  })

  it('normalize 丢掉无 key 与非对象行，只认 key 不认 name', () => {
    // 前提：混入旧形态 { name } 行与非对象
    const list = normalizeTemplateAssets([
      { key: 'adminAuth', value: { username: 'admin' } },
      { name: 'legacy', value: 'x' },
      'bad',
    ])

    // 期望：只剩 adminAuth，remark 缺省空串
    expect(list).toEqual([{ key: 'adminAuth', value: { username: 'admin' }, remark: '' }])
  })
})

describe('参数库 / mention 展平', () => {
  it('object 素材按字段展开 mention，标量素材单条', () => {
    // 前提：一条 object、一条标量素材
    const rows = [
      { key: 'adminAuth', value: { username: 'admin', token: '' }, remark: '管理员' },
      { key: 'tenantId', value: '1' },
    ]

    // 期望：mention 用 asset.key.field；参数库条目 remark 缺省回落 key
    expect(templateAssetMentionItems(rows).map((i) => i.label)).toEqual([
      'asset.adminAuth.username',
      'asset.adminAuth.token',
      'asset.tenantId',
    ])
    expect(templateAssetParamEntries(rows)[1]).toEqual({ key: 'tenantId', remark: 'tenantId', value: '1' })
  })
})

describe('templateEnvsToEnvParamRows', () => {
  it('envUrl 合成 baseUrl，变量按 key 去重', () => {
    // 前提：一个环境，两条同 key 变量
    const rows = templateEnvsToEnvParamRows([
      {
        envName: '默认环境',
        envUrl: 'http://localhost:8801',
        envVariables: [
          { key: 'timeout', remark: '', value: '3000' },
          { key: 'timeout', remark: '重复', value: '9999' },
        ],
      },
    ])

    // 期望：首行 baseUrl；timeout 只保留第一条
    expect(rows[0]).toMatchObject({ name: 'baseUrl', value: 'http://localhost:8801' })
    expect(rows.filter((r) => r.name === 'timeout')).toHaveLength(1)
  })
})
