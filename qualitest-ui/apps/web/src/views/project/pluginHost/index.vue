<template>
  <div class="app-container plugin-host-page">
    <el-alert
        :closable="false"
        class="plugin-host-page__alert"
        show-icon
        type="info"
        title="在此上传并管理质衡本机的插件包（全站共用）。项目挂载 → 项目详情；环境启用 → 环境管理 · 平台插件。"
    />
    <PluginPackageRegistryPanel :can-install="canInstall" />
  </div>
</template>

<script setup>
/**
 * 侧栏「插件管理」：宿主级包登记总管（不绑具体测试项目）。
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
