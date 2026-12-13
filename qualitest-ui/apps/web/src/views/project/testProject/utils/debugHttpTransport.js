/**
 * 项目级接口调试发送方式（test_project.debug_http_transport）。
 */
import { getTestProject, updateTestProject } from '@/api/project/testProject'
import { takeLegacyDebugHttpTransportPref } from './apiDebugUiPrefs'

/** @typedef {'browser' | 'browser-java-forward'} DebugHttpTransport */

/**
 * @param {unknown} mode
 * @returns {DebugHttpTransport}
 */
export function normalizeDebugHttpTransport(mode) {
  return mode === 'browser-java-forward' ? 'browser-java-forward' : 'browser'
}

/**
 * 库值为默认 browser 时，消费本机旧偏好并尝试写回项目一次。
 * @param {string|number} testProjectId
 * @param {unknown} dbMode
 * @returns {DebugHttpTransport}
 */
export function migrateLegacyDebugHttpTransport(testProjectId, dbMode) {
  let mode = normalizeDebugHttpTransport(dbMode)
  const legacy = takeLegacyDebugHttpTransportPref(testProjectId)
  if (mode === 'browser' && legacy === 'browser-java-forward') {
    mode = 'browser-java-forward'
    void updateTestProject({
      testProjectId,
      debugHttpTransport: mode,
    }).catch(() => {})
  }
  return mode
}

/**
 * 运行时无转发能力时回落浏览器直连。
 * @param {unknown} mode
 * @param {boolean} forwardAvailable
 * @returns {DebugHttpTransport}
 */
export function coerceDebugHttpTransportForRuntime(mode, forwardAvailable) {
  const normalized = normalizeDebugHttpTransport(mode)
  if (normalized === 'browser-java-forward' && !forwardAvailable) {
    return 'browser'
  }
  return normalized
}

/**
 * 从项目详情数据解析生效发送方式（含软迁移与运行时回落）。
 * @param {string|number} testProjectId
 * @param {{ debugHttpTransport?: string }|null|undefined} data
 * @param {{ forwardAvailable?: boolean }} [opts]
 * @returns {{ mode: DebugHttpTransport, fellBackFromForward: boolean }}
 */
export function resolveDebugHttpTransportFromProjectData(testProjectId, data, opts = {}) {
  const migrated = migrateLegacyDebugHttpTransport(testProjectId, data?.debugHttpTransport)
  const mode = coerceDebugHttpTransportForRuntime(migrated, !!opts.forwardAvailable)
  return {
    mode,
    fellBackFromForward: migrated === 'browser-java-forward' && mode === 'browser',
  }
}

/**
 * 拉取项目并解析生效发送方式。
 * @param {string|number} testProjectId
 * @param {{ forwardAvailable?: boolean }} [opts]
 * @returns {Promise<{ mode: DebugHttpTransport, fellBackFromForward: boolean, projectName: string, data: object|null }>}
 */
export function loadProjectDebugHttpTransport(testProjectId, opts = {}) {
  if (testProjectId == null || testProjectId === '') {
    return Promise.resolve({
      mode: 'browser',
      fellBackFromForward: false,
      projectName: '',
      data: null,
    })
  }
  return getTestProject(testProjectId)
    .then((res) => {
      const data = res.data ?? null
      const resolved = resolveDebugHttpTransportFromProjectData(testProjectId, data, opts)
      return {
        ...resolved,
        projectName: data?.projectName || '',
        data,
      }
    })
    .catch(() => ({
      mode: 'browser',
      fellBackFromForward: false,
      projectName: '',
      data: null,
    }))
}
