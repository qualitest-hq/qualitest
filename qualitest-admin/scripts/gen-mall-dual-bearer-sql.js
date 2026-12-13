/**
 * 把「管理端 Bearer」「客户端 Bearer」两套导出 JSON 合并成「商城双端 Bearer」一条
 * INSERT VALUES 片段，用于写入 V1__baseline.sql 的 test_project_template 种子。
 *
 * 合并结果：
 * - authProfiles：两条端（管理端 pathPrefix + 客户端 /api/）
 * - templateApis / templateFlows / templatePrompts：两端数组首尾相接
 * - templateAssets：adminAuth + clientAuth 口令
 * - templateEnvs：一条默认环境 http://localhost:8801
 *
 * 用法：node gen-mall-dual-bearer-sql.js <input.json> <output.sql>
 */
const fs = require('fs')

const inputPath = process.argv[2]
const outputPath = process.argv[3]
if (!inputPath || !outputPath) {
  console.error('usage: node gen-mall-dual-bearer-sql.js <input.json> <output.sql>')
  process.exit(1)
}

const rawText = fs.readFileSync(inputPath, 'utf8')
// 去掉查询工具可能追加在 JSON 末尾的耗时说明
const jsonText = rawText.replace(/\nQuery execution time:[\s\S]*$/, '').trim()
const rows = JSON.parse(jsonText)
const admin = rows.find((r) => r.template_name === '管理端 Bearer')
const client = rows.find((r) => r.template_name === '客户端 Bearer')
if (!admin || !client) {
  throw new Error('missing 管理端/客户端 Bearer templates')
}

const authProfiles = [
  {
    name: '管理端 Bearer',
    match: { pathPrefix: ['/system/', '/monitor/', '/tool/', '/web/'] },
    headerName: 'Authorization',
    headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
    responseConvention: {
      codePath: 'code',
      successValues: [200],
      messagePath: 'msg',
      dataPath: 'data',
    },
  },
  {
    name: '客户端 Bearer',
    match: { pathPrefix: ['/api/'] },
    headerName: 'Authorization',
    headerValueTemplate: 'Bearer {{asset.clientAuth.token}}',
    responseConvention: {
      codePath: 'code',
      successValues: [200],
      messagePath: 'msg',
      dataPath: 'data',
    },
  },
]

const templateApis = [...(admin.template_apis || []), ...(client.template_apis || [])]
const templateAssets = [
  { key: 'adminAuth', value: { username: 'admin', password: 'admin123' }, remark: '管理端口令' },
  { key: 'clientAuth', value: { mobile: '13800000001', password: 'Test@123456' }, remark: '客户端口令' },
]
const templateEnvs = [{ envName: '默认环境', envUrl: 'http://localhost:8801', envVariables: [] }]
const templateFlows = [...(admin.template_flows || []), ...(client.template_flows || [])]
const templatePrompts = [...(admin.template_prompts || []), ...(client.template_prompts || [])]

function j(v) {
  // V1 VALUES 风格：JSON 内双引号写成 \"
  return "'" + JSON.stringify(v).replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/'/g, "''") + "'"
}

const id = '2100000000000000003'
// VALUES 列序：id, name, authProfiles, apis, assets, envs, flows, prompts,
// enable, sort, remark, del, create_time, update_time
const sql = `-- 商城双端 Bearer：一模板含管理端+客户端 Profile / 素材 / 登录流
(${id},'商城双端 Bearer',${j(authProfiles)},${j(templateApis)},${j(templateAssets)},${j(templateEnvs)},${j(templateFlows)},${j(templatePrompts)},1,30,'管理端+客户端双端鉴权冷启动；建项勾本套即可',0,'2026-08-19 10:54:45',NULL)
`

fs.writeFileSync(outputPath, sql, 'utf8')
console.log(
  'wrote',
  outputPath,
  'apis=',
  templateApis.length,
  'flows=',
  templateFlows.length,
  'bytes=',
  sql.length,
)
