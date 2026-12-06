import { invokeEnvPlugin } from '@/api/project/pluginHost'

/**
 * 解析插件顶栏横幅文案中的占位符，避免页面原样显示 {{…}}。
 * 当前支持 {{clock.now}}：对拨钟插件调 clock.read，取返回里的 now；
 * 失败或未识别的占位符替换为「—」。
 */

const CLOCK_PLUGIN_ID = 'qualitest.sut-sys-clock-dial'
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
 * 若横幅列表需要 {{clock.now}}，向当前环境读一次拨钟；否则不发请求。
 *
 * @param {string|number|null|undefined} envId
 * @param {Array<{ pluginId?: string, text?: string }>} banners
 * @returns {Promise<Record<string, string>>} 占位符 → 替换值
 */
async function loadPlaceholderValues(envId, banners) {
  const values = {}
  const list = Array.isArray(banners) ? banners : []
  const needsClock = list.some((b) => String(b?.text || '').includes(CLOCK_NOW_TOKEN))
  if (!needsClock || envId == null || envId === '') {
    return values
  }
  try {
    const res = await invokeEnvPlugin(envId, {
      pluginId: CLOCK_PLUGIN_ID,
      capability: 'clock.read',
      args: {},
    })
    const now = extractClockNow(res?.data)
    values[CLOCK_NOW_TOKEN] = now || '—'
  } catch {
    values[CLOCK_NOW_TOKEN] = '—'
  }
  return values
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
  const values = await loadPlaceholderValues(envId, list)
  return list.map((b) => ({
    ...b,
    text: applyBannerPlaceholders(b.text, values),
  }))
}
