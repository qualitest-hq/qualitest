/**
 * 画布编辑/跑流/导出/造流门禁 facade（第 4 期）。
 *
 * 合成：模板只读 ∩ 系统菜单权限 ∩ 项目 capabilities。
 * 写锁（useFlowEditLease）只做顶栏占用提示，不在此拦截本地编辑。
 * 项目权限未加载完时不放行（避免顶栏先亮后灭）；UI 用 permissionsReady / *DeniedReason 明示。
 */
import { computed } from 'vue';
import { ElMessage } from 'element-plus';

import { checkPermi } from '@/utils/permission';

import { useFlowCanvasStore } from '../stores/flowCanvasStore';

export function useFlowCanvasPermissions() {
  const store = useFlowCanvasStore();
  /** 是否处于模板预制流画布 */
  const isTemplateCanvas = computed(() => store.canvasMode === 'template');

  const caps = computed(() => new Set(store.capabilities || []));

  /** 项目权限已就绪（模板画布无需加载，视为就绪） */
  const permissionsReady = computed(() => isTemplateCanvas.value || store.capabilitiesLoaded);

  /** 是否允许打开造流 AI；模板 / 未就绪 / 无权限 → false */
  const canUseAiDesign = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!checkPermi(['project:testProject:query'])) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('ai:flow:design');
  });

  /** 是否允许改图与保存；模板 / 未就绪 / 无权限 → false */
  const canEditFlow = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!checkPermi(['project:testProject:edit'])) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('flow:edit');
  });

  /** 是否允许执行或停止场景 */
  const canRunFlow = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('flow:run');
  });

  /** 是否允许导出图（按查看测试流权限） */
  const canExportFlow = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('flow:view');
  });

  const editDeniedReason = computed(() => {
    if (isTemplateCanvas.value) return '模板画布只读，无法编辑';
    if (!checkPermi(['project:testProject:edit'])) return '当前账号无编辑权限';
    if (!store.capabilitiesLoaded) return '项目权限加载中…';
    if (!caps.value.has('flow:edit')) return '当前账号无编辑权限';
    return '';
  });

  const runDeniedReason = computed(() => {
    if (isTemplateCanvas.value) return '模板画布不可执行';
    if (!store.capabilitiesLoaded) return '项目权限加载中…';
    if (!caps.value.has('flow:run')) return '当前账号无执行权限';
    return '';
  });

  const aiDeniedReason = computed(() => {
    if (isTemplateCanvas.value) return '模板画布不可使用 AI 助手';
    if (!checkPermi(['project:testProject:query'])) return '当前账号无查询权限，无法使用 AI 助手';
    if (!store.capabilitiesLoaded) return '项目权限加载中…';
    if (!caps.value.has('ai:flow:design')) return '当前账号无造流 AI 权限';
    return '';
  });

  /** 无编辑权时 toast 统一文案并返回 false */
  function guardEdit(actionHint = '操作'): boolean {
    if (canEditFlow.value) return true;
    const reason = editDeniedReason.value || `当前无法${actionHint}`;
    ElMessage.warning(reason.includes('无法') ? reason : `${reason}，无法${actionHint}`);
    return false;
  }

  return {
    canUseAiDesign,
    canEditFlow,
    canRunFlow,
    canExportFlow,
    isTemplateCanvas,
    permissionsReady,
    editDeniedReason,
    runDeniedReason,
    aiDeniedReason,
    guardEdit,
  };
}
