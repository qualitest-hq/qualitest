<template>
  <section class="plugin-panel">
    <header class="plugin-panel__head">
      <h3 class="plugin-panel__title">已登记插件包</h3>
    </header>
    <el-upload
        v-if="canInstall"
        :auto-upload="false"
        :limit="1"
        :file-list="zipFileList"
        accept=".zip"
        :on-change="onZipChange"
        :on-remove="onZipRemove"
        drag
    >
      <div class="el-upload__text">将插件 zip 拖到此处，或<em>点击选择</em></div>
    </el-upload>
    <div class="plugin-panel__toolbar">
      <el-button
          v-if="canInstall"
          :disabled="!zipFile"
          :loading="installSaving"
          size="small"
          type="primary"
          @click="submitZip"
      >
        安装到质衡
      </el-button>
      <el-button
          v-if="canInstall"
          :loading="discoverSaving"
          size="small"
          @click="runDiscover"
      >
        重新发现
      </el-button>
      <el-button size="small" :loading="loading" @click="reload">刷新已登记</el-button>
    </div>
    <el-table v-loading="loading" :data="packages" empty-text="暂无已登记插件包" size="small" style="width: 100%">
      <el-table-column label="名称" min-width="140">
        <template #default="{ row }">
          <strong>{{ row.displayName || row.pluginId }}</strong>
        </template>
      </el-table-column>
      <el-table-column label="标识 / 版本" min-width="200">
        <template #default="{ row }">
          <code>{{ row.pluginId }}</code> @ {{ row.version || '-' }}
        </template>
      </el-table-column>
      <el-table-column label="hostVersion" width="140">
        <template #default="{ row }">
          <span v-if="row.hostVersionMin != null">
            min={{ row.hostVersionMin }}<template v-if="row.hostVersionMax != null">, max={{ row.hostVersionMax }}</template>
          </span>
          <span v-else class="plugin-panel__muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="兼容" width="120">
        <template #default="{ row }">
          <el-tag v-if="row.hostCompatible === false" size="small" type="warning">宿主不兼容</el-tag>
          <el-tag v-else size="small" type="success">兼容</el-tag>
        </template>
      </el-table-column>
    </el-table>
  </section>
</template>

<script setup>
/**
 * 宿主级插件包登记面板：上传 zip、发现、刷新列表；展示 hostVersion 与兼容态。
 * 归属 pluginHost（全站包总管），不依赖具体测试项目。
 */
import { getCurrentInstance, onMounted, ref } from 'vue'
import {
  discoverPluginPackages,
  installPluginPackage,
  listPluginPackages,
} from '@/api/project/pluginHost'

const props = defineProps({
  /** 是否允许装包 / 发现（由调用方用平台 edit 权算出） */
  canInstall: { type: Boolean, default: false },
})

const emit = defineEmits(['loaded'])
const { proxy } = getCurrentInstance() || {}

const loading = ref(false)
const installSaving = ref(false)
const discoverSaving = ref(false)
const packages = ref([])
const zipFile = ref(null)
const zipFileList = ref([])

function onZipChange(uploadFile, uploadFiles) {
  zipFile.value = uploadFile?.raw || null
  zipFileList.value = uploadFiles || []
}

function onZipRemove() {
  zipFile.value = null
  zipFileList.value = []
}

function reload() {
  loading.value = true
  listPluginPackages()
    .then((res) => {
      packages.value = Array.isArray(res?.data) ? res.data : []
      emit('loaded', packages.value)
    })
    .catch(() => {
      packages.value = []
      emit('loaded', [])
    })
    .finally(() => {
      loading.value = false
    })
}

function submitZip() {
  if (!zipFile.value) {
    proxy?.$modal?.msgWarning?.('请先选择 zip')
    return
  }
  installSaving.value = true
  installPluginPackage(zipFile.value)
    .then((res) => {
      if (res.code === 200) {
        const id = res.data?.pluginId || ''
        const ver = res.data?.version || ''
        proxy?.$modal?.msgSuccess?.(`已安装 ${id}@${ver}`)
        zipFile.value = null
        zipFileList.value = []
        reload()
      } else {
        proxy?.$modal?.msgError?.(res.msg || '安装失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '安装失败'))
    .finally(() => {
      installSaving.value = false
    })
}

function runDiscover() {
  discoverSaving.value = true
  discoverPluginPackages()
    .then((res) => {
      if (res.code === 200) {
        proxy?.$modal?.msgSuccess?.(`发现完成，更新 ${res.data ?? 0} 条`)
        reload()
      } else {
        proxy?.$modal?.msgError?.(res.msg || '发现失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '发现失败'))
    .finally(() => {
      discoverSaving.value = false
    })
}

onMounted(() => {
  reload()
})

defineExpose({ reload, packages })
</script>

<style scoped src="../../plugin-panel.css"></style>
