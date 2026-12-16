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
      <!-- 提示：安装时按包内 SHA256SUMS 核对文件摘要，不向包外查找哈希 -->
      <div class="el-upload__tip">zip 根目录须含说明书与 SHA256SUMS，装包只核对本包清单</div>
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
      <el-table-column v-if="canInstall" label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button
              :loading="uninstallingId === row.pluginId"
              icon="Delete"
              link
              size="small"
              type="danger"
              @click="openUninstallDialog(row)"
          >
            卸载
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
        v-model="uninstallVisible"
        :close-on-click-modal="false"
        title="卸载插件包"
        width="560px"
        @closed="resetUninstallDialog"
    >
      <p class="plugin-uninstall__lead">
        将清除测试流中该插件步骤、软删挂载与环境绑定、删除质衡插件目录中的该包。
        未列出的被测机请自行执行 uninstall.sh。
      </p>
      <p v-if="uninstallTarget" class="plugin-uninstall__target">
        <strong>{{ uninstallTarget.displayName || uninstallTarget.pluginId }}</strong>
        <code>{{ uninstallTarget.pluginId }}</code>
      </p>
      <el-checkbox v-model="uninstallCliEnabled" :disabled="!uninstallCandidates.length">
        同时卸载被测 CLI
      </el-checkbox>
      <div v-loading="candidatesLoading" class="plugin-uninstall__envs">
        <el-empty
            v-if="!candidatesLoading && !uninstallCandidates.length"
            description="无绑定环境；仅清除质衡侧"
            :image-size="48"
        />
        <el-checkbox-group v-else v-model="selectedCliEnvIds" :disabled="!uninstallCliEnabled">
          <div
              v-for="env in uninstallCandidates"
              :key="env.envId"
              class="plugin-uninstall__env"
          >
            <el-checkbox :disabled="!env.canUninstallCli" :label="String(env.envId)">
              {{ env.projectName || '项目' }} / {{ env.envName || env.envId }}
              <span class="plugin-panel__muted">
                · {{ env.channelKind || '-' }}
                <template v-if="env.canUninstallCli"> · 代理可达</template>
                <template v-else> · 需自行卸 CLI</template>
              </span>
            </el-checkbox>
          </div>
        </el-checkbox-group>
      </div>
      <template #footer>
        <el-button @click="uninstallVisible = false">取消</el-button>
        <el-button :loading="!!uninstallingId" type="danger" @click="submitUninstall">
          确认卸载
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
/**
 * 宿主级插件包登记面板：上传 zip、发现、卸载（可勾选卸被测 CLI）、刷新列表。
 * 上传安装时服务端按包内 SHA256SUMS 核对文件摘要，清单缺失或摘要不符会安装失败。
 * 归属 pluginHost（全站包总管），不依赖具体测试项目。
 */
import { getCurrentInstance, onMounted, ref, watch } from 'vue'
import {
  discoverPluginPackages,
  installPluginPackage,
  listPluginPackages,
  listPluginUninstallCandidates,
  uninstallPluginPackage,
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
/** 正在卸载的插件 id；空串表示无进行中的卸载 */
const uninstallingId = ref('')
const packages = ref([])
const zipFile = ref(null)
const zipFileList = ref([])

const uninstallVisible = ref(false)
const uninstallTarget = ref(null)
const candidatesLoading = ref(false)
const uninstallCandidates = ref([])
const uninstallCliEnabled = ref(false)
const selectedCliEnvIds = ref([])

watch(uninstallCliEnabled, (on) => {
  if (!on) {
    selectedCliEnvIds.value = []
    return
  }
  selectedCliEnvIds.value = uninstallCandidates.value
      .filter((e) => e.canUninstallCli)
      .map((e) => String(e.envId))
})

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

function resetUninstallDialog() {
  uninstallTarget.value = null
  uninstallCandidates.value = []
  uninstallCliEnabled.value = false
  selectedCliEnvIds.value = []
  candidatesLoading.value = false
}

/**
 * 打开卸包对话框并拉取绑定环境候选。
 */
function openUninstallDialog(row) {
  const pluginId = String(row?.pluginId || '').trim()
  if (!pluginId) return
  resetUninstallDialog()
  uninstallTarget.value = row
  uninstallVisible.value = true
  candidatesLoading.value = true
  listPluginUninstallCandidates(pluginId)
    .then((res) => {
      uninstallCandidates.value = Array.isArray(res?.data) ? res.data : []
    })
    .catch((err) => {
      uninstallCandidates.value = []
      proxy?.$modal?.msgError?.(err?.message || err?.msg || '加载候选环境失败')
    })
    .finally(() => {
      candidatesLoading.value = false
    })
}

function submitUninstall() {
  const pluginId = String(uninstallTarget.value?.pluginId || '').trim()
  if (!pluginId) return
  const cliIds = uninstallCliEnabled.value ? [...selectedCliEnvIds.value] : []
  uninstallingId.value = pluginId
  uninstallPluginPackage(pluginId, cliIds)
    .then((res) => {
      if (res?.code === 200) {
        const failed = Array.isArray(res.data?.cliUninstallFailed) ? res.data.cliUninstallFailed : []
        if (failed.length) {
          proxy?.$modal?.msgWarning?.(
              `已卸载 ${pluginId}；${failed.length} 个环境卸 CLI 失败，请到被测机自行处理`,
          )
        } else {
          proxy?.$modal?.msgSuccess?.(`已卸载 ${pluginId}`)
        }
        uninstallVisible.value = false
        reload()
      } else {
        proxy?.$modal?.msgError?.(res?.msg || '卸载失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '卸载失败'))
    .finally(() => {
      uninstallingId.value = ''
    })
}

onMounted(() => {
  reload()
})

defineExpose({ reload, packages })
</script>

<style scoped src="../../plugin-panel.css"></style>
<style scoped>
.plugin-uninstall__lead {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
}
.plugin-uninstall__target {
  margin: 0 0 12px;
  display: flex;
  gap: 8px;
  align-items: baseline;
  flex-wrap: wrap;
}
.plugin-uninstall__envs {
  margin-top: 12px;
  min-height: 48px;
}
.plugin-uninstall__env {
  margin: 6px 0;
}
</style>
