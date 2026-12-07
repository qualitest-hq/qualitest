/**
 * 环境插件 UI 投影（/env/{id}/ui）的单份缓存。
 * 画布顶栏 / 调色板、环境管理插件区、跑流前快照检查都从这里取；
 * 启用 / 停用后调用 refresh，version 自增，订阅方据此重取，避免各处各拉一份互相过期。
 */
import { ref } from 'vue'
import { getEnvPluginUi } from '@/api/project/pluginHost'

/** envId → 请求 Promise（进行中或已完成） */
const cache = new Map()
/** 任一环境投影失效时自增 */
const version = ref(0)

function keyOf(envId) {
  return String(envId ?? '').trim()
}

function arr(v) {
  return Array.isArray(v) ? v : []
}

/** 把接口 data 收成固定形状 */
function normalize(data) {
  return {
    badges: arr(data?.badges),
    banners: arr(data?.banners),
    paletteNodes: arr(data?.paletteNodes),
    env: arr(data?.env),
  }
}

/**
 * 取某环境插件 UI 投影；默认命中缓存，force 时重拉并覆盖缓存。
 * 请求失败不留缓存，下次再拉。
 */
export function loadPluginEnvUi(envId, { force = false } = {}) {
  const key = keyOf(envId)
  if (!key) return Promise.resolve(normalize(null))
  if (!force && cache.has(key)) return cache.get(key)
  const pending = getEnvPluginUi(key)
    .then((res) => normalize(res?.data))
    .catch((e) => {
      if (cache.get(key) === pending) cache.delete(key)
      throw e
    })
  cache.set(key, pending)
  return pending
}

/**
 * 某环境插件启停后调用：重拉一次写入缓存，再通知订阅方（订阅方命中新缓存，不再重复请求）。
 */
export async function refreshPluginEnvUi(envId) {
  try {
    return await loadPluginEnvUi(envId, { force: true })
  } finally {
    version.value += 1
  }
}

/** 组件内使用：load / refresh / version（watch version 以在启停后重拉） */
export function usePluginEnvUi() {
  return { load: loadPluginEnvUi, refresh: refreshPluginEnvUi, version }
}

/**
 * 环境行里是否有「可用」插件声明了指定挂点：已启用且宿主兼容。
 * @param {Array<{ enabled?: boolean, hostCompatible?: boolean, hooks?: Array<{ name?: string }> }>} envRows
 * @param {string} hookName
 */
export function hasEnabledHook(envRows, hookName) {
  if (!hookName) return false
  return arr(envRows).some(
    (p) =>
      !!p?.enabled &&
      p.hostCompatible !== false &&
      arr(p.hooks).some((h) => h?.name === hookName),
  )
}
