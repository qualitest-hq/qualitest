<template>
  <div class="app-container plugin-host-page">
    <el-alert
        :closable="false"
        class="plugin-host-page__alert"
        show-icon
        type="info"
        title="在此上传、卸载并管理质衡本机的插件包（全站共用）。卸载会清流上该插件步骤并可勾选卸被测 CLI；发现目录副本可能被重新发现。项目挂载 → 项目详情；环境启用 → 环境管理 · 平台插件。"
    />
    <PluginPackageRegistryPanel :can-install="canInstall" />
  </div>
</template>

<script setup>
/**
 * 侧栏「平台配置 → 插件管理」：宿主级包登记总管（不绑具体测试项目）。
 */
import { computed } from 'vue'
import { checkPermi } from '@/utils/permission'
import PluginPackageRegistryPanel from './components/PluginPackageRegistryPanel.vue'

const canInstall = computed(() => checkPermi(['project:testPluginPackage:edit']))
</script>

<style scoped>
.plugin-host-page__alert {
  margin-bottom: 16px;
}
</style>
