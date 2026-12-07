import { invokeEnvPlugin } from '@/api/project/pluginHost'

/**
 * 解析插件顶栏横幅文案中的占位符，避免页面原样显示 {{…}}。
 * 当前支持 {{clock.now}}：对声明该横幅的插件（banner.pluginId）调 clock.read，取返回里的 now；
 * 失败或未识别的占位符替换为「—」。
 */

const CLOCK_NOW_TOKEN = '{{clock.now}}'
const UNKNOWN_PLACEHOLDER = /\{\{[^}]+\}\}/g

/**
 * 从 Invoke 响应里取出时钟 now 字符串。
 * 优先 data.now，其次尝试解析 stdout JSON。
 */
function extractClockNow(payload) {
  if (!payload || typeof payload !== 'object') return null
  const direct = payload.now
  if (direct != null && String(direct).trim()) {
    return String(direct).trim()
  }
  const stdout = payload.stdout
  if (typeof stdout === 'string' && stdout.trim()) {
    try {
      const parsed = JSON.parse(stdout.trim())
      if (parsed?.now != null && String(parsed.now).trim()) {
        return String(parsed.now).trim()
      }
    } catch {
      // stdout 非 JSON 则放弃
    }
  }
  return null
}

/**
 * 向声明横幅的插件读一次 clock.read，取 now；失败返回「—」。
 */
async function readClockNow(envId, pluginId) {
  try {
    const res = await invokeEnvPlugin(envId, { pluginId, capability: 'clock.read', args: {} })
    return extractClockNow(res?.data) || '—'
  } catch {
    return '—'
  }
}

/**
 * 按横幅所属插件加载占位符值；文案不含已知占位符的横幅不发请求，同一插件只读一次。
 *
 * @param {string|number|null|undefined} envId
 * @param {Array<{ pluginId?: string, text?: string }>} banners
 * @returns {Promise<Record<string, Record<string, string>>>} pluginId → (占位符 → 替换值)
 */
async function loadPlaceholderValues(envId, banners) {
  const byPlugin = {}
  if (envId == null || envId === '') return byPlugin
  const pluginIds = new Set()
  for (const b of banners) {
    const pid = String(b?.pluginId || '').trim()
    if (pid && String(b?.text || '').includes(CLOCK_NOW_TOKEN)) pluginIds.add(pid)
  }
  await Promise.all([...pluginIds].map(async (pid) => {
    byPlugin[pid] = { [CLOCK_NOW_TOKEN]: await readClockNow(envId, pid) }
  }))
  return byPlugin
}

/**
 * 用已加载的占位符表替换单条文案；剩余 {{…}} 一律换成「—」。
 */
export function applyBannerPlaceholders(text, values = {}) {
  let out = String(text ?? '')
  for (const [token, value] of Object.entries(values)) {
    if (!token) continue
    out = out.split(token).join(value == null || value === '' ? '—' : String(value))
  }
  return out.replace(UNKNOWN_PLACEHOLDER, '—')
}

/**
 * 复制横幅列表并解析每条 text 中的占位符。
 *
 * @param {string|number|null|undefined} envId
 * @param {Array<Record<string, unknown>>} banners
 * @returns {Promise<Array<Record<string, unknown>>>}
 */
export async function resolvePluginBanners(envId, banners) {
  const list = Array.isArray(banners) ? banners.map((b) => ({ ...b })) : []
  if (!list.length) return list
  const byPlugin = await loadPlaceholderValues(envId, list)
  return list.map((b) => ({
    ...b,
    text: applyBannerPlaceholders(b.text, byPlugin[String(b?.pluginId || '').trim()]),
  }))
}
