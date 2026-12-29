/**
 * 画布编辑 / 跑流 / 导出 / 造流 AI 的门禁。
 *
 * 放行条件同时满足：非模板画布、系统菜单权限通过、项目 capabilities 已加载且包含对应能力。
 * 跑流还须具备项目编辑权限。
 * 写锁只做顶栏占用提示，不在这里拦截本地编辑。
 * 项目权限未加载完时一律不放行，UI 用 permissionsReady 与 *DeniedReason 给出原因。
 */
import { computed } from 'vue';
import { ElMessage } from 'element-plus';

import { checkPermi } from '@/utils/permission';

import { useFlowCanvasStore } from '../stores/flowCanvasStore';

export function useFlowCanvasPermissions() {
  const store = useFlowCanvasStore();
  /** 是否处于模板预制流画布（流图只读；接口共享结构可经弹窗写回草稿） */
  const isTemplateCanvas = computed(() => store.canvasMode === 'template');

  /** 项目能力集合 */
  const caps = computed(() => new Set(store.capabilities || []));

  /** 权限是否已可判定：模板画布无需拉项目能力，直接视为就绪 */
  const permissionsReady = computed(() => isTemplateCanvas.value || store.capabilitiesLoaded);

  /** 是否允许打开造流 AI */
  const canUseAiDesign = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!checkPermi(['project:testProject:query'])) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('ai:flow:design');
  });

  /** 是否允许改图与保存 */
  const canEditFlow = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!checkPermi(['project:testProject:edit'])) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('flow:edit');
  });

  /** 是否允许执行或停止场景跑流：模板画布禁止；菜单须有项目编辑权限，且具备 flow:run */
  const canRunFlow = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!checkPermi(['project:testProject:edit'])) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('flow:run');
  });

  /** 是否允许导出图（需要查看测试流能力） */
  const canExportFlow = computed(() => {
    if (isTemplateCanvas.value) return false;
    if (!store.capabilitiesLoaded) return false;
    return caps.value.has('flow:view');
  });

  /** 无法编辑时的原因文案；可编辑时为空串 */
  const editDeniedReason = computed(() => {
    if (isTemplateCanvas.value) return '模板画布流图只读；接口结构可经节点弹窗写回草稿';
    if (!checkPermi(['project:testProject:edit'])) return '当前账号无编辑权限';
    if (!store.capabilitiesLoaded) return '项目权限加载中…';
    if (!caps.value.has('flow:edit')) return '当前账号无编辑权限';
    return '';
  });

  /** 无法跑流时的原因文案；可跑时为空串 */
  const runDeniedReason = computed(() => {
    if (isTemplateCanvas.value) return '模板画布不可执行';
    if (!checkPermi(['project:testProject:edit'])) return '当前账号无项目编辑权限，无法跑流';
    if (!store.capabilitiesLoaded) return '项目权限加载中…';
    if (!caps.value.has('flow:run')) return '当前账号无执行权限';
    return '';
  });

  /** 无法使用造流 AI 时的原因文案；可用时为空串 */
  const aiDeniedReason = computed(() => {
    if (isTemplateCanvas.value) return '模板画布不可使用 AI 助手';
    if (!checkPermi(['project:testProject:query'])) return '当前账号无查询权限，无法使用 AI 助手';
    if (!store.capabilitiesLoaded) return '项目权限加载中…';
    if (!caps.value.has('ai:flow:design')) return '当前账号无造流 AI 权限';
    return '';
  });

  /**
   * 无编辑权时弹出统一警告并返回 false；有权返回 true。
   * @param actionHint 动作短名，拼进「无法××」提示
   */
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
