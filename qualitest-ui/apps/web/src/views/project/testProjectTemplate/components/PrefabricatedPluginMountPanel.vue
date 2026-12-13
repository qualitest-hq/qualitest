<template>
  <div class="tpl-prefab-section prefab-plugin-mount-panel">
    <div class="tpl-prefab-section__head">
      <span class="tpl-prefab-section__title">预制插件挂载</span>
      <el-button v-if="!readOnly" link type="primary" @click="addRow">＋ 添加挂载</el-button>
    </div>
    <div class="tpl-prefab-section__body">
      <p class="tpl-prefab-section__hint">
        勾选模板时按 pluginId 写入项目挂载（已有则跳过）。不安装插件包，也不自动启用环境插件。
        包未登记时仍可保留条目；Apply 会写挂载并提示先去插件管理装包。
      </p>
      <el-empty
        v-if="!rows.length"
        :description="readOnly ? '暂无预制插件挂载' : '暂无挂载，点击「添加挂载」'"
        :image-size="56"
      />
      <div
        v-for="(row, index) in displayRows"
        :key="row.key"
        class="prefab-plugin-mount-panel__card"
        :class="{ 'is-missing': row.unregistered }"
      >
        <div class="prefab-plugin-mount-panel__card-head">
          <el-select
            v-if="!readOnly"
            v-model="row.source.pluginId"
            filterable
            allow-create
            default-first-option
            clearable
            placeholder="选择或输入 pluginId"
            style="width: min(100%, 360px)"
            @change="onPluginChange(row.source)"
          >
            <el-option
              v-for="opt in packageOptions"
              :key="opt.pluginId"
              :label="opt.label"
              :value="opt.pluginId"
            />
          </el-select>
          <div v-else class="prefab-plugin-mount-panel__ro-id">
            <code>{{ row.source.pluginId || '—' }}</code>
          </div>
          <el-tag v-if="row.unregistered" type="warning" size="small">
            包未登记
          </el-tag>
          <el-button
            v-if="!readOnly"
            link
            type="danger"
            @click="removeRow(index)"
          >删除</el-button>
        </div>
        <PluginSchemaForm
          v-if="row.mountSchema"
          v-model="row.source.mountJson"
          :disabled="readOnly"
          :schema="row.mountSchema"
        />
        <el-input
          v-else
          v-model="row.source.mountJsonText"
          :disabled="readOnly"
          :rows="3"
          type="textarea"
          placeholder='mountJson，例如 {"bindAlias":"demo-mall"}'
          @change="commitMountJsonText(row.source)"
        />
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 预制插件挂载面板：编辑模板上的 templatePluginMounts。
 * 每行含 pluginId 与 mountJson；勾选模板进项目时按 pluginId 写入项目挂载，不装包、不打开环境启用。
 * 宿主已登记且说明书声明了项目挂载字段时用 schema 表单；未登记行标「包未登记」并用 JSON 文本编辑，仍可保存进模板。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { listPluginPackages } from '@/api/project/pluginHost'
import PluginSchemaForm from '@/views/project/testProject/components/PluginSchemaForm.vue'
import { buildMountCards } from '@/views/project/testProject/utils/pluginMountSchema'

const props = defineProps({
  /** 只读查看时禁用编辑。 */
  readOnly: { type: Boolean, default: false },
})

/** 与表单绑定的挂载数组：[{ pluginId, mountJson }] */
const list = defineModel({ type: Array, default: () => [] })

/** 宿主已登记的插件包列表（用于下拉与 schema）。 */
const packages = ref([])
/** 编辑器内部行（含 mountJsonText 便于未登记时文本编辑）。 */
const rows = ref([])
/** 防止 list ↔ rows 双向同步时互相触发。 */
let syncing = false

/** pluginId → 挂载卡片（含 mountSchema）。 */
const mountCardById = computed(() => {
  const map = new Map()
  for (const card of buildMountCards(packages.value)) {
    map.set(card.pluginId, card)
  }
  return map
})

/** 已登记 pluginId 集合。 */
const registeredIds = computed(() => new Set((packages.value || []).map((p) => p.pluginId).filter(Boolean)))

/**
 * 下拉选项：已登记包 + 当前行里尚未登记的 pluginId（标「未登记」以便保留模板残留）。
 */
const packageOptions = computed(() => {
  const opts = (packages.value || [])
    .filter((p) => p?.pluginId)
    .map((p) => ({
      pluginId: p.pluginId,
      label: p.displayName ? `${p.displayName}（${p.pluginId}）` : p.pluginId,
    }))
  const known = new Set(opts.map((o) => o.pluginId))
  for (const row of rows.value) {
    const id = String(row?.pluginId || '').trim()
    if (id && !known.has(id)) {
      opts.push({ pluginId: id, label: `${id}（未登记）` })
      known.add(id)
    }
  }
  return opts
})

/** 取某插件说明书中的项目挂载 schema；无则 null（改用 JSON 文本）。 */
function mountSchemaOf(pluginId) {
  return mountCardById.value.get(String(pluginId || '').trim())?.mountSchema || null
}

/**
 * 模板展示行：一次算好未登记标记与 schema，避免模板里重复计算。
 */
const displayRows = computed(() =>
  rows.value.map((source, index) => {
    const pluginId = String(source?.pluginId || '').trim()
    return {
      key: `${pluginId || 'row'}-${index}`,
      source,
      unregistered: !!pluginId && !registeredIds.value.has(pluginId),
      mountSchema: mountSchemaOf(pluginId),
    }
  }),
)

/** v-model 数组 → 内部编辑行（补齐 mountJson / mountJsonText）。 */
function toEditorRows(source) {
  return (Array.isArray(source) ? source : []).map((row) => {
    const pluginId = String(row?.pluginId || '').trim()
    let mountJson = row?.mountJson
    if (mountJson == null || typeof mountJson !== 'object' || Array.isArray(mountJson)) {
      mountJson = {}
    } else {
      mountJson = { ...mountJson }
    }
    return {
      pluginId,
      mountJson,
      mountJsonText: JSON.stringify(mountJson, null, 2),
    }
  })
}

/** 内部行写回 v-model：丢掉空 pluginId，只保留 { pluginId, mountJson }。 */
function emitList() {
  if (props.readOnly || syncing) return
  const next = rows.value
    .map((row) => {
      const pluginId = String(row.pluginId || '').trim()
      if (!pluginId) return null
      let mountJson = row.mountJson
      if (!mountJson || typeof mountJson !== 'object' || Array.isArray(mountJson)) {
        mountJson = {}
      }
      return { pluginId, mountJson: { ...mountJson } }
    })
    .filter(Boolean)
  if (JSON.stringify(next) === JSON.stringify(list.value || [])) return
  syncing = true
  list.value = next
  queueMicrotask(() => {
    syncing = false
  })
}

/** 从 v-model 重载内部行。 */
function loadFromList() {
  syncing = true
  rows.value = toEditorRows(list.value)
  queueMicrotask(() => {
    syncing = false
  })
}

/** 追加一行空挂载。 */
function addRow() {
  rows.value.push({ pluginId: '', mountJson: {}, mountJsonText: '{}' })
}

/** 删除指定下标行并写回。 */
function removeRow(index) {
  rows.value.splice(index, 1)
  emitList()
}

/** 切换 pluginId：有 schema 时保证 mountJson 为对象，并同步文本。 */
function onPluginChange(row) {
  const schema = mountSchemaOf(row.pluginId)
  if (schema && (!row.mountJson || typeof row.mountJson !== 'object')) {
    row.mountJson = {}
  }
  row.mountJsonText = JSON.stringify(row.mountJson || {}, null, 2)
  emitList()
}

/**
 * 未登记行：把 textarea 中的 JSON 解析进 mountJson。
 * 解析失败时不写回（输入过程中允许暂时非法）。
 */
function commitMountJsonText(row) {
  try {
    const parsed = JSON.parse(String(row.mountJsonText || '').trim() || '{}')
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return
    }
    row.mountJson = parsed
    emitList()
  } catch {
    /* 输入中，暂不提交 */
  }
}

watch(
  () => list.value,
  () => {
    if (syncing) return
    loadFromList()
  },
  { deep: true, immediate: true },
)

watch(
  rows,
  () => {
    if (syncing || props.readOnly) return
    for (const row of rows.value) {
      if (mountSchemaOf(row.pluginId)) {
        row.mountJsonText = JSON.stringify(row.mountJson || {}, null, 2)
      }
    }
    emitList()
  },
  { deep: true },
)

onMounted(async () => {
  try {
    const res = await listPluginPackages()
    packages.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    packages.value = []
  }
})
</script>

<style scoped lang="scss">
.prefab-plugin-mount-panel__card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 10px;

  &.is-missing {
    border-color: var(--el-color-warning-light-5);
    background: var(--el-color-warning-light-9);
  }
}

.prefab-plugin-mount-panel__card-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.prefab-plugin-mount-panel__ro-id {
  font-size: 13px;
}
</style>
