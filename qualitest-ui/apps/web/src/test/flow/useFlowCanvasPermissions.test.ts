/**
 * 覆盖画布权限判断：
 * 项目权限未加载完不放行编辑和跑流；加载后按权限编码放行；模板画布只读。
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'

vi.mock('@/utils/permission', () => ({
  checkPermi: vi.fn(() => true),
}))

vi.mock('element-plus', () => ({
  ElMessage: { warning: vi.fn(), success: vi.fn(), info: vi.fn(), error: vi.fn() },
}))

import { checkPermi } from '@/utils/permission'
import { useFlowCanvasPermissions } from '@/views/project/testFlow/composables/useFlowCanvasPermissions'

describe('useFlowCanvasPermissions', () => {
  beforeEach(() => {
    setupFreshPinia()
    vi.mocked(checkPermi).mockReturnValue(true)
  })

  it('perms 未加载时不放行编辑/执行', () => {
    const store = useFlowCanvasStore()
    store.canvasMode = 'project'
    store.permsLoaded = false
    store.perms = ['flow:edit', 'flow:run']

    const { canEditFlow, canRunFlow, permissionsReady, editDeniedReason } = useFlowCanvasPermissions()
    expect(permissionsReady.value).toBe(false)
    expect(canEditFlow.value).toBe(false)
    expect(canRunFlow.value).toBe(false)
    expect(editDeniedReason.value).toContain('加载中')
  })

  it('加载后按 perms 放行', () => {
    const store = useFlowCanvasStore()
    store.canvasMode = 'project'
    store.permsLoaded = true
    store.perms = ['flow:edit', 'flow:run', 'flow:view', 'ai:flow:design']

    const { canEditFlow, canRunFlow, canExportFlow, canUseAiDesign } = useFlowCanvasPermissions()
    expect(canEditFlow.value).toBe(true)
    expect(canRunFlow.value).toBe(true)
    expect(canExportFlow.value).toBe(true)
    expect(canUseAiDesign.value).toBe(true)
  })

  it('模板画布一律只读', () => {
    const store = useFlowCanvasStore()
    store.canvasMode = 'template'
    store.permsLoaded = true
    store.perms = ['flow:edit', 'flow:run']

    const { canEditFlow, canRunFlow, isTemplateCanvas, editDeniedReason } = useFlowCanvasPermissions()
    expect(isTemplateCanvas.value).toBe(true)
    expect(canEditFlow.value).toBe(false)
    expect(canRunFlow.value).toBe(false)
    expect(editDeniedReason.value).toContain('模板')
  })
})
