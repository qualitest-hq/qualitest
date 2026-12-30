/**
 * 项目设置抽屉逻辑：拉取用户项目上下文、Token 与项目级 HTTP 调试传输。
 * 抽屉内多端鉴权是否可写看 project:edit；Token 与 MCP 区块是否可见看 token:use。
 * MCP 工具范围由当前用户在项目中的 mcp 读、写流、跑流、导入接口权限决定。
 * 拉取失败时权限列表清空，抽屉按无权限处理。
 */
import { computed, reactive, ref } from 'vue'

import { myProjectContext } from '@/api/project/testProject'
import { refreshProjectTokenByProjectId } from '@/api/project/testProjectUserSetting'
import { getHttpForwardAvailability, isWebDebugTransportSwitchable } from '@/transport/runtime'

import { loadProjectDebugHttpTransport } from '../utils/debugHttpTransport'
import { parseProjectPerms } from '../utils/projectPerms'

const TOOLBAR_NO_ENV_ID = '0'

export function useProjectSettingDrawer(getProxy) {
  const projectSettingDrawerVisible = ref(false)
  const activeTestProjectId = ref(null)
  const activeProjectName = ref('')
  const settingContext = ref(null)
  /** 当前用户在该项目的权限编码列表 */
  const perms = ref([])
  const settingLoading = ref(false)
  const projectHttpTransport = ref('browser')

  const settingForm = reactive({
    testProjectUserSettingId: null,
    testProjectId: null,
    testProjectEnvId: TOOLBAR_NO_ENV_ID,
    projectToken: '',
  })

  const forwardAvail = computed(() => getHttpForwardAvailability())
  const showHttpTransportSetting = computed(() => isWebDebugTransportSwitchable())

  const drawerTitle = computed(() => {
    const name = activeProjectName.value?.trim()
    return name ? `${name} · 项目设置` : '项目设置'
  })

  function loadHttpTransportFromProject(testProjectId) {
    if (!testProjectId) {
      projectHttpTransport.value = 'browser'
      return Promise.resolve()
    }
    return loadProjectDebugHttpTransport(testProjectId, {
      forwardAvailable: forwardAvail.value.available,
    }).then(({ mode, projectName }) => {
      if (String(activeTestProjectId.value) !== String(testProjectId)) {
        return
      }
      projectHttpTransport.value = mode
      if (!activeProjectName.value && projectName) {
        activeProjectName.value = projectName
      }
    })
  }

  function applySettingFromContext(setting) {
    if (setting) {
      settingForm.testProjectUserSettingId = setting.testProjectUserSettingId
      settingForm.testProjectId = setting.testProjectId
      settingForm.testProjectEnvId = setting.testProjectEnvId ?? TOOLBAR_NO_ENV_ID
      settingForm.projectToken = setting.projectToken || ''
    } else {
      settingForm.testProjectUserSettingId = null
      settingForm.testProjectId = activeTestProjectId.value
      settingForm.testProjectEnvId = TOOLBAR_NO_ENV_ID
      settingForm.projectToken = ''
    }
  }

  /** 拉取个人设置与权限编码列表，供 Token 区与抽屉权限判断。失败时权限清空。 */
  function fetchProjectContext(drawerLoading = false) {
    const testProjectId = activeTestProjectId.value
    if (!testProjectId) {
      return Promise.resolve()
    }
    if (drawerLoading) {
      settingLoading.value = true
    }
    return myProjectContext(testProjectId)
      .then((res) => {
        const setting = res.data?.setting ?? null
        settingContext.value = setting
        perms.value = parseProjectPerms(res.data)
        applySettingFromContext(setting)
      })
      .catch(() => {
        settingContext.value = null
        perms.value = []
        applySettingFromContext(null)
      })
      .finally(() => {
        if (drawerLoading) {
          settingLoading.value = false
        }
      })
  }

  function openProjectSetting(row) {
    openProjectSettingById(row.testProjectId, row.projectName || '')
  }

  function openProjectSettingById(testProjectId, projectName = '') {
    activeTestProjectId.value = testProjectId
    activeProjectName.value = projectName || ''
    void loadHttpTransportFromProject(testProjectId)
    projectSettingDrawerVisible.value = true
  }

  function getSettingOnDrawerOpen() {
    return fetchProjectContext(true)
  }

  function handleRefreshToken() {
    const proxy = getProxy()
    const testProjectId = activeTestProjectId.value
    if (!testProjectId || !proxy) {
      return
    }
    proxy.$modal.confirm('刷新Token后，旧的Token将失效，是否确认刷新？').then(() => {
      refreshProjectTokenByProjectId(testProjectId).then((response) => {
        if (response.code === 200) {
          proxy.$modal.msgSuccess('Token刷新成功，新Token已生成')
          settingForm.projectToken = response.data
          if (settingContext.value !== null) {
            settingContext.value = {
              ...settingContext.value,
              projectToken: response.data,
            }
          }
        } else {
          proxy.$modal.msgError(response.msg || 'Token刷新失败')
        }
      }).catch(() => {
        proxy.$modal.msgError('Token刷新失败')
      })
    }).catch(() => {})
  }

  return {
    projectSettingDrawerVisible,
    activeTestProjectId,
    activeProjectName,
    settingContext,
    perms,
    settingLoading,
    settingForm,
    projectHttpTransport,
    forwardAvail,
    showHttpTransportSetting,
    drawerTitle,
    openProjectSetting,
    openProjectSettingById,
    getSettingOnDrawerOpen,
    handleRefreshToken,
  }
}
