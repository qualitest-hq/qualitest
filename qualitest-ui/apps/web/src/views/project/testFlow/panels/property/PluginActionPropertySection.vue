<template>
  <div class="prop-form">
    <div class="field">
      <label>pluginId</label>
      <input
        :value="node.data?.pluginId ?? ''"
        type="text"
        placeholder="qualitest.sut-sys-clock-dial"
        @input="(e) => patch({ pluginId: e.target.value })"
      />
    </div>
    <div class="field">
      <label>contributionId</label>
      <input
        :value="node.data?.contributionId ?? ''"
        type="text"
        placeholder="clock-advance"
        @input="(e) => patch({ contributionId: e.target.value })"
      />
    </div>
    <div class="field">
      <label>capability</label>
      <input
        :value="node.data?.capability ?? ''"
        type="text"
        placeholder="clock.advance"
        @input="(e) => patch({ capability: e.target.value })"
      />
    </div>
    <!-- 调色板贡献带了 argsSchema 时用表单编辑 config；否则退回 JSON -->
    <div v-if="argsSchema" class="field">
      <label>能力参数</label>
      <PluginSchemaForm
        :schema="argsSchema"
        :model-value="configObject"
        @update:model-value="onConfigForm"
      />
      <div class="field__hint">按插件调色板贡献的参数 schema 填写；可用态按当前环境启用集即时算</div>
    </div>
    <div v-else class="field">
      <label>config（JSON）</label>
      <textarea :value="configText" rows="6" @change="onConfig" />
      <div class="field__hint">能力参数对象；当前贡献无 argsSchema 时用手改 JSON</div>
    </div>
    <AlwaysRunPropertySection :node="node" />
  </div>
</template>

<script setup>
/**
 * 插件动作节点属性面板。
 * 编辑 pluginId / contributionId / capability；
 * 若当前环境调色板能匹配到该贡献的 argsSchema，则用 schema 表单编辑 config，否则用手改 JSON。
 */
import { computed, inject, ref, unref } from 'vue';
import { useFlowNodes } from '../../composables/useFlowNodes';
import AlwaysRunPropertySection from './AlwaysRunPropertySection.vue';
import PluginSchemaForm from '@/views/project/testProject/components/PluginSchemaForm.vue';
import { resolveArgsSchema } from '@/utils/plugin/paletteUi';

const props = defineProps({
  /** 当前选中的插件动作节点 */
  node: { type: Object, required: true },
});

const { patchNodeData } = useFlowNodes();

/** 布局注入的已启用调色板贡献（含 argsSchema） */
const pluginPaletteNodes = inject('pluginPaletteNodes', ref([]));

/** 匹配调色板 argsSchema；无可用 schema 时退回 JSON 编辑 */
const argsSchema = computed(() => resolveArgsSchema(unref(pluginPaletteNodes), props.node.data));

/** 供 schema 表单绑定的 config 对象 */
const configObject = computed(() => {
  const c = props.node.data?.config;
  return c && typeof c === 'object' && !Array.isArray(c) ? c : {};
});

/** 能力参数的格式化 JSON 文本，用于文本框回显；序列化失败时回退为空对象 */
const configText = computed(() => {
  try {
    return JSON.stringify(props.node.data?.config ?? {}, null, 2);
  } catch {
    return '{}';
  }
});

/** 把局部字段合并写回当前节点数据 */
function patch(p) {
  patchNodeData(props.node.id, p);
}

/** schema 表单变更：整份 config 对象写回 */
function onConfigForm(next) {
  patch({ config: next && typeof next === 'object' ? next : {} });
}

/** 参数文本框变更：解析为 JSON 后写回节点；JSON 非法时忽略本次输入，保留原值 */
function onConfig(e) {
  try {
    patch({ config: JSON.parse(e.target.value || '{}') });
  } catch {
    /* JSON 非法，忽略本次修改 */
  }
}
</script>

<style scoped lang="scss">
@use '../../styles/propPanel.scss' as prop;
@include prop.flow-prop-panel-root;
</style>
