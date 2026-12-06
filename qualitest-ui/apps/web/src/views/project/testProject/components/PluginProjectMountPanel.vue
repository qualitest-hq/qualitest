<template>
  <section class="plugin-panel">
    <header class="plugin-panel__head">
      <h3 class="plugin-panel__title">本项目挂载</h3>
    </header>
    <el-empty
        v-if="!loading && !mountCards.length"
        description="当前已登记包无需项目挂载，或尚无已登记包"
        :image-size="64"
    />
    <div v-loading="loading">
      <div v-for="card in mountCards" :key="card.pluginId" class="plugin-mount-card">
        <header class="plugin-mount-card__head">
          <h4 class="plugin-mount-card__title">{{ card.displayName }}挂载</h4>
          <p class="plugin-mount-card__hint">
            插件 <code>{{ card.pluginId }}</code>
          </p>
        </header>
        <PluginSchemaForm
            v-model="mountDrafts[card.pluginId]"
            :disabled="!canEdit || savingId === card.pluginId"
            :schema="card.mountSchema"
        />
        <div class="plugin-panel__toolbar">
          <el-button
              v-if="canEdit"
              :loading="savingId === card.pluginId"
              size="small"
              type="primary"
              @click="saveCard(card)"
          >
            保存挂载
          </el-button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
/**
 * 本项目插件挂载面板：自拉已登记包 + 挂载记录，按说明书 projectMount 渲染并保存。
 * 包列表属登记表只读依赖；不要求父页再传 packages。
 */
import { computed, getCurrentInstance, reactive, ref, watch } from 'vue'
import {
  listPluginPackages,
  listProjectPluginMounts,
  saveProjectPluginMount,
} from '@/api/project/pluginHost'
import PluginSchemaForm from './PluginSchemaForm.vue'
import { buildMountCards } from '../utils/pluginMountSchema'

const props = defineProps({
  testProjectId: { type: [String, Number], required: true },
  /** 是否可编辑挂载（成员 plugin:mount:edit + 平台 F 权，由父页算出） */
  canEdit: { type: Boolean, default: false },
})

const { proxy } = getCurrentInstance() || {}
const loading = ref(false)
const packages = ref([])
const mountDrafts = reactive({})
const savingId = ref('')

const mountCards = computed(() => buildMountCards(packages.value))

function ensureDraftKeys() {
  for (const card of mountCards.value) {
    if (!mountDrafts[card.pluginId]) {
      mountDrafts[card.pluginId] = {}
    }
  }
}

function clearDrafts() {
  Object.keys(mountDrafts).forEach((k) => delete mountDrafts[k])
}

function loadPackagesAndMounts() {
  const pid = props.testProjectId
  clearDrafts()
  if (!pid) {
    packages.value = []
    return
  }
  loading.value = true
  listPluginPackages()
    .then((res) => {
      packages.value = Array.isArray(res?.data) ? res.data : []
    })
    .catch(() => {
      packages.value = []
    })
    .then(() => listProjectPluginMounts(pid))
    .then((res) => {
      const rows = Array.isArray(res?.data) ? res.data : []
      for (const row of rows) {
        if (!row?.pluginId) continue
        try {
          const obj = typeof row.mountJson === 'string' ? JSON.parse(row.mountJson || '{}') : (row.mountJson || {})
          mountDrafts[row.pluginId] = obj && typeof obj === 'object' ? { ...obj } : {}
        } catch {
          mountDrafts[row.pluginId] = {}
        }
      }
      ensureDraftKeys()
    })
    .catch(() => {
      ensureDraftKeys()
    })
    .finally(() => {
      loading.value = false
    })
}

function saveCard(card) {
  const pid = props.testProjectId
  if (!pid) {
    proxy?.$modal?.msgError?.('缺少项目 ID')
    return
  }
  const mountJson = { ...(mountDrafts[card.pluginId] || {}) }
  savingId.value = card.pluginId
  saveProjectPluginMount(pid, { pluginId: card.pluginId, mountJson })
    .then((res) => {
      if (res.code === 200) {
        proxy?.$modal?.msgSuccess?.(`${card.displayName}挂载已保存`)
      } else {
        proxy?.$modal?.msgError?.(res.msg || '保存失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '保存失败'))
    .finally(() => {
      savingId.value = ''
    })
}

watch(
  () => props.testProjectId,
  () => {
    loadPackagesAndMounts()
  },
  { immediate: true },
)
</script>

<style scoped src="../../plugin-panel.css"></style>
<style scoped>
.plugin-mount-card {
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.plugin-mount-card:last-child {
  border-bottom: none;
}
.plugin-mount-card__title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
}
.plugin-mount-card__hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
