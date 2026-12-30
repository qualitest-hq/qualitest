<template>
  <div class="plugins-page">
    <el-row :gutter="10" class="mb8 toolbar-row">
      <el-col :span="1.5">
        <el-button icon="ArrowLeft" plain @click="goBack">返回项目</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
            v-if="canListPackages"
            plain
            type="primary"
            @click="goHostPlugins"
        >
          插件管理
        </el-button>
      </el-col>
      <el-col :span="12">
        <h2 class="plugins-page__title">插件挂载{{ projectName ? ` · ${projectName}` : '' }}</h2>
      </el-col>
    </el-row>

    <el-alert
        :closable="false"
        class="plugins-page__alert"
        show-icon
        type="info"
        title="本页只改本项目的挂载。装包到侧栏「平台配置 → 插件管理」；启用到环境管理 · 平台插件。"
    />

    <PluginProjectMountPanel
        v-if="canViewMount"
        :can-edit="canEditMount"
        :test-project-id="testProjectId"
    />
    <p v-else class="plugins-page__denied">
      当前账号没有插件挂载查看权限。
    </p>
  </div>
</template>

<script setup>
/**
 * 项目内插件挂载页：只编本项目挂载；装包走侧栏「平台配置 → 插件管理」。
 * 查看、编辑挂载按钮同时看平台菜单权限和当前用户在本项目的 plugin:mount 权限。
 * 权限未加载完成前先隐藏挂载操作。
 */
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { checkPermi } from '@/utils/permission'
import { useProjectPerms } from '@/views/project/testProject/composables/useProjectPerms'
import { useProjectTabTitle } from '@/views/project/testFlow/composables/useProjectTabTitle'
import PluginProjectMountPanel from './components/PluginProjectMountPanel.vue'

const route = useRoute()
const router = useRouter()
const testProjectId = computed(() => String(route.params.testProjectId ?? ''))
const { projectName, loadProjectName } = useProjectTabTitle(route, () => '插件挂载')
/** 当前用户在本项目的权限；挂载查看、编辑还要同时具备对应平台菜单权限 */
const { has: hasPerm } = useProjectPerms(testProjectId)

const canListPackages = computed(() => checkPermi(['project:testPluginPackage:list']))
const canViewMount = computed(() =>
  checkPermi(['project:testPluginProjectMount:query']) && hasPerm('plugin:mount:view'),
)
const canEditMount = computed(() =>
  checkPermi(['project:testPluginProjectMount:edit']) && hasPerm('plugin:mount:edit'),
)

function goBack() {
  router.push(`/project/testProject/detail/${testProjectId.value}`)
}

function goHostPlugins() {
  router.push('/platformConfig/pluginHost')
}

onMounted(() => {
  loadProjectName(testProjectId.value)
})
</script>

<style scoped>
.plugins-page {
  padding: 16px 20px 32px;
}
.plugins-page__title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  line-height: 32px;
}
.plugins-page__alert {
  margin-bottom: 16px;
}
.plugins-page__denied {
  color: var(--el-text-color-secondary);
}
.toolbar-row {
  margin-bottom: 12px;
  align-items: center;
}
</style>
