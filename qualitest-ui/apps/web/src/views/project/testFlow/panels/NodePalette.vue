<template>
  <div class="node-palette">
    <div
        v-for="[type, cfg] in paletteTypes"
        :key="type"
        :data-type="type"
        :style="{ '--palette-accent': cfg.color }"
        class="palette-item"
        draggable="true"
        @dblclick="onDblClick(type)"
        @dragstart="onDragStart($event, type)"
    >
      <div :style="{ background: cfg.color }" class="palette-item__icon">{{ cfg.icon }}</div>
      <div class="palette-item__info">
        <div class="palette-item__name">{{ cfg.label }}</div>
        <div class="palette-item__hint">{{ cfg.desc }}</div>
      </div>
    </div>
    <!-- 已启用插件贡献的步骤：落点类型仍是 pluginAction，并预填插件 id / 贡献 id / 能力名 -->
    <div
        v-for="node in pluginPaletteNodes"
        :key="`plugin-${node.pluginId}-${node.id}`"
        :style="{ '--palette-accent': pluginActionColor }"
        class="palette-item"
        draggable="true"
        @dblclick="onPluginDblClick(node)"
        @dragstart="onPluginDragStart($event, node)"
    >
      <div :style="{ background: pluginActionColor }" class="palette-item__icon">PA</div>
      <div class="palette-item__info">
        <div class="palette-item__name">{{ node.label || node.id }}</div>
        <div class="palette-item__hint">{{ node.pluginId }} · {{ node.capability }}</div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 左栏节点库。
 * 上方是内置节点类型（拖拽或双击添加）；下方列出当前环境已启用插件贡献的步骤，
 * 落点类型统一为 pluginAction，并预填插件 id、贡献 id、能力名。
 */
import { computed, inject, type Ref } from 'vue'

import { NODE_TYPES, type FlowNodeTypeKey } from '../constants/nodeTypes'
import { useFlowNodes } from '../composables/useFlowNodes'
import { useFlowCanvasStore } from '../stores/flowCanvasStore'

const { addNodeAtCenter } = useFlowNodes()
const store = useFlowCanvasStore()

/** 由画布布局注入：当前环境已启用插件的调色板贡献列表 */
const pluginPaletteNodes = inject<Ref<Array<Record<string, unknown>>>>(
  'pluginPaletteNodes',
  computed(() => []) as unknown as Ref<Array<Record<string, unknown>>>,
)
const pluginActionColor = NODE_TYPES.pluginAction.color

/**
 * 内置节点类型列表。
 * HTTP 返回仅在画布已有 HTTP 入口时出现；子流返回同理；其余类型始终可添加。
 * 通用「插件步骤」始终保留，具体插件贡献另列于下方。
 */
const paletteTypes = computed(() => {
  const onCanvas = new Set(store.nodes.map((n) => n.type));
  const hasHttpEntry = onCanvas.has('http-entry');
  const hasSubflowEntry = onCanvas.has('subflow-entry');

  return (Object.entries(NODE_TYPES) as Array<[FlowNodeTypeKey, (typeof NODE_TYPES)[FlowNodeTypeKey]]>)
    .filter(([type]) => {
      if (type === 'http-return') return hasHttpEntry;
      if (type === 'subflow-return') return hasSubflowEntry;
      return true;
    });
});

/** 拖拽内置类型：只携带 nodeType */
function onDragStart(event, type) {
  event.dataTransfer?.setData('nodeType', type)
  if (event.dataTransfer) event.dataTransfer.effectAllowed = 'copy'
}

/** 双击内置类型：在画布中心添加该类型空节点 */
function onDblClick(type) {
  addNodeAtCenter(type)
}

/** 把插件调色板项转成 pluginAction 节点的 data 预填（展示名单独进 name） */
function pluginOverride(node: Record<string, unknown>) {
  return {
    name: String(node.label || node.id || '插件步骤'),
    pluginId: String(node.pluginId || ''),
    contributionId: String(node.id || ''),
    capability: String(node.capability || ''),
    config: {},
  }
}

/** 拖拽插件贡献：nodeType=pluginAction，另带 pluginPalette JSON 预填 */
function onPluginDragStart(event: DragEvent, node: Record<string, unknown>) {
  event.dataTransfer?.setData('nodeType', 'pluginAction')
  event.dataTransfer?.setData('pluginPalette', JSON.stringify(pluginOverride(node)))
  if (event.dataTransfer) event.dataTransfer.effectAllowed = 'copy'
}

/** 双击插件贡献：中心添加已预填的 pluginAction */
function onPluginDblClick(node: Record<string, unknown>) {
  addNodeAtCenter('pluginAction', pluginOverride(node))
}
</script>

<style scoped lang="scss">
.node-palette {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.palette-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: var(--pd-radius-sm);
  border: 1px solid var(--pd-border-subtle);
  background: var(--pd-surface-elevated);
  cursor: grab;
  transition: all 0.15s ease;
  user-select: none;

  &:hover {
    border-color: color-mix(in srgb, var(--palette-accent, var(--pd-primary)) 40%, var(--pd-border-subtle));
    box-shadow: var(--pd-shadow-card);
    transform: translateY(-1px);
  }

  &:active {
    cursor: grabbing;
  }
}

.palette-item__icon {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  font-size: 11px;
  font-weight: 700;
  color: #fff;
  flex-shrink: 0;
  align-self: center;
}

.palette-item__info {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 2px;
}

.palette-item__name {
  font-weight: 600;
  font-size: 12px;
  line-height: 1.35;
}

.palette-item__hint {
  font-size: 11px;
  color: var(--pd-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
