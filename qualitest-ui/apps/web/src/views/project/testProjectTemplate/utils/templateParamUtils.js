/**
 * 模板预制素材 templateAssets（{ key, value, remark }，与项目素材库同形）：
 * 规范化、与变量条目扁平行互转、参数库 / mention 共用展平；以及预制环境变量条目工具。
 */
import {
  parseVariableEntries,
} from '@/views/project/testProject/utils/variableEntryUtils'
/** @typedef {{ key: string, value?: unknown, remark?: string }} TemplateAssetRow */
/** @typedef {{ id?: number|null, key: string, remark?: string, value: unknown }} VariableEntry */

/**
 * 规范化 templateAssets：丢掉非对象与无 key 的行。
 * @param {unknown} assets
 * @returns {TemplateAssetRow[]}
 */
export function normalizeTemplateAssets(assets) {
  /** @type {TemplateAssetRow[]} */
  const out = []
  ;(Array.isArray(assets) ? assets : []).forEach((row) => {
    if (!row || typeof row !== 'object') return
    const key = String(row.key || '').trim()
    if (!key) return
    out.push({
      key,
      value: row.value,
      remark: row.remark != null ? String(row.remark) : '',
    })
  })
  return out
}

/**
 * templateAssets → 变量条目列表（供 entriesToSheetRows）。
 * @param {unknown[]} assets
 * @returns {VariableEntry[]}
 */
export function templateAssetsToVariableEntries(assets) {
  return normalizeTemplateAssets(assets).map((row) => ({
    id: null,
    key: row.key,
    remark: row.remark || '',
    value: row.value != null ? row.value : '',
  }))
}

/**
 * 变量条目列表 → templateAssets（丢掉无 key）。
 * @param {VariableEntry[]} entries
 * @returns {TemplateAssetRow[]}
 */
export function variableEntriesToTemplateAssets(entries) {
  return (entries || [])
    .map((entry) => ({
      key: String(entry?.key || '').trim(),
      value: entry?.value ?? '',
      remark: entry?.remark != null ? String(entry.remark) : '',
    }))
    .filter((row) => row.key)
}

/**
 * 规范化预制环境 envVariables 为变量条目数组。
 * @param {unknown} raw
 * @returns {VariableEntry[]}
 */
export function normalizeEnvVariableEntries(raw) {
  if (Array.isArray(raw)) {
    return raw
      .filter((item) => item && typeof item === 'object' && String(item.key || '').trim())
      .map((item) => ({
        id: item.id != null ? item.id : null,
        key: String(item.key).trim(),
        remark: item.remark != null ? String(item.remark) : '',
        value: item.value !== undefined ? item.value : '',
      }))
  }
  if (typeof raw === 'string') {
    return parseVariableEntries(raw)
  }
  return []
}

/**
 * 提交/落库用的 envVariables：去掉 id，只留 key/remark/value。
 * @param {unknown} raw
 */
export function persistEnvVariableEntries(raw) {
  return normalizeEnvVariableEntries(raw).map((item) => ({
    key: item.key,
    remark: item.remark || '',
    value: item.value !== undefined ? item.value : '',
  }))
}

/**
 * templateEnvs → 参数库 env 预览行（含 envUrl 合成的 baseUrl）。
 * @param {unknown[]} envs
 */
export function templateEnvsToEnvParamRows(envs) {
  const list = Array.isArray(envs) ? envs : []
  const rows = []
  const seen = new Set()
  for (const env of list) {
    if (!env || typeof env !== 'object') continue
    const url = String(env.envUrl || '').trim()
    if (url && !seen.has('baseUrl')) {
      seen.add('baseUrl')
      rows.push({ name: 'baseUrl', value: url, remark: '环境前置 URL' })
    }
    for (const entry of normalizeEnvVariableEntries(env.envVariables)) {
      const key = String(entry.key || '').trim()
      if (!key || seen.has(key)) continue
      seen.add(key)
      rows.push({
        name: key,
        value: entry.value ?? '',
        remark: entry.remark != null ? String(entry.remark) : '',
      })
    }
  }
  return rows
}

/**
 * 画布 env 预览：仅来自 templateEnvs。
 * @param {Array<{ name: string, value?: unknown, remark?: string }>} fromEnvs
 */
export function mergeEnvPreviewRows(fromEnvs) {
  const byKey = new Map()
  for (const row of fromEnvs || []) {
    const name = String(row?.name || '').trim()
    if (name) byKey.set(name, row)
  }
  return [...byKey.values()]
}

/** 参数库：素材行 → { key, remark, value } 列表 */
export function templateAssetParamEntries(assetRows) {
  return normalizeTemplateAssets(assetRows).map((row) => ({
    key: row.key,
    remark: row.remark || row.key,
    value: row.value != null ? row.value : '',
  }))
}

/** @mention：素材候选项 */
export function templateAssetMentionItems(assetRows) {
  return normalizeTemplateAssets(assetRows).flatMap((row) => {
    const v = row.value
    if (v && typeof v === 'object' && !Array.isArray(v)) {
      return Object.keys(v).map((field) => ({
        id: `${row.key}.${field}`,
        label: `asset.${row.key}.${field}`,
        detail: row.remark || '模板素材',
      }))
    }
    return [{
      id: row.key,
      label: `asset.${row.key}`,
      detail: row.remark || '模板素材',
    }]
  })
}
