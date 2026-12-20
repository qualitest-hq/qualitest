<template>
  <section v-if="envId" class="env-section plugin-env-section">
    <div class="env-section-head">
      <h3 class="env-section-title">平台插件</h3>
      <el-button :loading="loading" link type="primary" @click="reload()">刷新</el-button>
    </div>
    <el-alert v-if="errorText" :closable="false" :title="errorText" show-icon type="error" class="plugin-env-section__alert" />
    <el-empty v-if="!loading && !items.length" description="暂无已登记插件" :image-size="64" />

    <div v-for="item in items" :key="item.pluginId" class="plugin-env-card">
      <div class="plugin-env-card__head">
        <div>
          <div class="plugin-env-card__title">
            {{ item.displayName || item.pluginId }}
            <el-tag v-if="isHostIncompatible(item)" size="small" type="warning">宿主不兼容</el-tag>
            <el-tag v-else-if="item.env?.badge?.text" size="small" :type="toneToTag(item.env.badge.tone)">
              {{ item.env.badge.text }}
            </el-tag>
          </div>
          <p class="plugin-env-card__hint">
            <code>{{ item.pluginId }}</code>
            <!-- 卡片直接展示已登记插件包的版本，便于和后面的 CLI 检查结果对照 -->
            <span> · 包版本 {{ item.version || '-' }}</span>
            <span v-if="item.remarks"> · {{ item.remarks }}</span>
          </p>
          <p v-if="isHostIncompatible(item)" class="env-prod-warn plugin-env-card__host-warn">
            本包 hostVersion 不接纳当前质衡契约代际（CURRENT={{ item.hostCurrent ?? '?' }}），已启用也不会 Invoke；请安装兼容包后再用。
          </p>
        </div>
        <el-switch
            :model-value="!!item.enabled"
            :disabled="switchDisabled(item)"
            :loading="busyId === item.pluginId"
            active-text="启用"
            inactive-text="停用"
            @change="(v) => onToggle(item, v)"
        />
      </div>

      <!-- 按插件自带的 configSchema 渲染环境配置；启用前可编辑，启用后只读展示 -->
      <PluginSchemaForm
          v-if="item.configSchema && (!item.enabled || draftConfigs[item.pluginId])"
          v-model="draftConfigs[item.pluginId]"
          :disabled="readonly || !!item.enabled"
          :schema="item.configSchema"
      />

      <div v-if="isRuntimeActive(item)" class="plugin-env-card__actions">
        <template v-for="action in actionsOf(item)" :key="action.id || action.capability">
          <el-button size="small" @click="openAction(item, action)">{{ action.label || action.capability }}</el-button>
        </template>
        <template v-if="item.providesExecChannel">
          <el-button size="small" :loading="pingBusy === item.pluginId" @click="onPing(item)">代理探活</el-button>
        </template>
        <template v-if="item.pushProducts?.length">
          <el-button
              v-for="p in item.pushProducts"
              :key="p.productId"
              size="small"
              :loading="pushBusy === p.productId"
              @click="onPushInstall(item, p.productId)"
          >
            推送安装 {{ p.productId }}
          </el-button>
          <el-button size="small" :loading="bindBusy" @click="onPushBind(item)">推送 bind</el-button>
        </template>
      </div>

      <!-- 声明了 CLI 的插件才显示版本检查；未启用时也可以检查 -->
      <div v-if="item.hasCli" class="plugin-env-card__version">
        <el-button size="small" :loading="!!versionBusy[item.pluginId]" @click="onCheckVersion(item)">
          检查 CLI 版本
        </el-button>
        <el-alert
            v-if="versionResults[item.pluginId]"
            :closable="false"
            show-icon
            :type="cliVersionAlertType(versionResults[item.pluginId].status)"
            class="plugin-env-card__version-result"
        >
          <template #title>
            <!-- 主句列出两个版本；版本不一致时在后面接升级引导 -->
            <span>{{ cliVersionSummary(versionResults[item.pluginId]) }}</span>
            <span v-if="upgradeGuide(item)" class="plugin-env-card__upgrade"> {{ upgradeGuide(item) }}</span>
          </template>
        </el-alert>
      </div>

      <p v-if="itemErrors[item.pluginId]" class="env-prod-warn">{{ itemErrors[item.pluginId] }}</p>

      <PluginEnvRemotePanel
          v-if="isRuntimeActive(item) && panelEntry(item) && openPanels[item.pluginId] === 'remote'"
          :plugin-id="item.pluginId"
          :entry="panelEntry(item)"
          :ctx="remoteCtx(item)"
      />
      <PluginInvokeTablePanel
          v-else-if="isRuntimeActive(item) && openPanels[item.pluginId]?.panel === 'invoke-table'"
          :env-id="envId"
          :plugin-id="item.pluginId"
          :list-capability="openPanels[item.pluginId].capability || 'list'"
          :list-key="openPanels[item.pluginId].listKey || 'saves'"
          :id-field="openPanels[item.pluginId].idField || 'saveId'"
          :columns="openPanels[item.pluginId].columns"
          :delete-capability="guessDeleteCapability(item)"
          :readonly="readonly"
          :title="openPanels[item.pluginId].label || '列表'"
      />
    </div>
  </section>
</template>

<script setup>
/**
 * 环境管理里的平台插件通用壳。
 * 拉取该环境下的插件列表后，统一画启用开关、配置表单、能力按钮和远程面板。
 * 卡片同时显示插件包版本；声明了 CLI 的插件可以手动检查被测端 CLI 版本，并在不一致时给出升级引导。
 * 具体字段与按钮由各插件返回数据驱动，本组件不写死某一插件的表单项。
 * 宿主不兼容时展示提示、禁止新启用并隐藏能力操作区；已经启用的插件仍可停用。
 */
import { getCurrentInstance, reactive, ref, watch } from 'vue'
import { checkPermi } from '@/utils/permission'
import {
  checkPluginCliVersion,
  disableEnvPlugin,
  enableEnvPlugin,
  invokeEnvPlugin,
  pingSutPushAgent,
  sutPushBind,
  sutPushInstall,
} from '@/api/project/pluginHost'
import { usePluginEnvUi } from '@/utils/plugin/pluginEnvUi'
import {
  cliVersionAlertType,
  cliVersionSummary,
  cliVersionUpgradeGuide,
} from '@/utils/plugin/pluginCliVersion'
/** 环境 configSchema 表单：JSON Schema 原样渲染 */
import PluginSchemaForm from './PluginSchemaForm.vue'
import PluginEnvRemotePanel from './PluginEnvRemotePanel.vue'
import PluginInvokeTablePanel from './PluginInvokeTablePanel.vue'

const props = defineProps({
  envId: { type: [String, Number], required: true },
  readonly: { type: Boolean, default: false },
  /** 已持久化的允许还原标记；破坏性插件启用前须为 1 */
  allowDestructiveReset: { type: Number, default: 0 },
})

const { proxy } = getCurrentInstance() || {}
const pluginEnvUi = usePluginEnvUi()

const loading = ref(false)
const errorText = ref('')
/** 当前环境插件列表（含 configSchema、启用态等） */
const items = ref([])
/** 各插件配置草稿：pluginId → 表单对象；启用时序列化提交，启用后只读回显 */
const draftConfigs = reactive({})
const itemErrors = reactive({})
const busyId = ref('')
const openPanels = reactive({})
const pingBusy = ref('')
const pushBusy = ref('')
const bindBusy = ref(false)
/** 各插件版本检查进行中：pluginId → true */
const versionBusy = reactive({})
/** 各插件最近一次 CLI 版本检查结果：pluginId → 接口返回 */
const versionResults = reactive({})

function toneToTag(tone) {
  if (tone === 'warning') return 'warning'
  if (tone === 'danger') return 'danger'
  if (tone === 'success') return 'success'
  return 'info'
}

function actionsOf(item) {
  const actions = item?.env?.actions
  return Array.isArray(actions) ? actions : []
}

function panelEntry(item) {
  return item?.env?.panel?.entry || ''
}

function capabilitiesOf(item) {
  const caps = item?.capabilities
  return Array.isArray(caps) ? caps : []
}

/**
 * 是否宿主代际不兼容。
 * 仅当列表字段 hostCompatible 明确为 false 时成立；字段缺失按兼容处理。
 */
function isHostIncompatible(item) {
  return item?.hostCompatible === false
}

/**
 * 是否可展示运行期操作（能力按钮、探活、推送、远程面板等）。
 * 须已启用且 hostVersion 接纳当前宿主。
 */
function isRuntimeActive(item) {
  return !!item?.enabled && !isHostIncompatible(item)
}

function enableBlocked(item) {
  // 按说明书 capabilities[].gate=destructive 判断是否须先开总闸；后端仍会再校验
  if (Number(props.allowDestructiveReset) === 1) return false
  if (item?.enabled) return false
  const caps = capabilitiesOf(item)
  return caps.some((c) => c?.gate === 'destructive')
}

/**
 * 启用开关是否禁用。
 * 只读或操作中禁用；已启用时允许关掉；未启用时若宿主不兼容或破坏性总闸未开则禁用。
 */
function switchDisabled(item) {
  if (props.readonly || busyId.value === item.pluginId) return true
  if (!checkPermi(['project:testPluginEnvBinding:edit'])) return true
  if (item?.enabled) return false
  if (isHostIncompatible(item)) return true
  return enableBlocked(item)
}

function guessDeleteCapability(item) {
  // 优先说明书 actions 上声明的 deleteCapability；再扫 capabilities 名含 .delete
  const fromAction = actionsOf(item).find((a) => a?.deleteCapability)?.deleteCapability
  if (fromAction) return fromAction
  const del = capabilitiesOf(item).find((c) => typeof c?.name === 'string' && c.name.endsWith('.delete'))
  return del?.name || ''
}

/**
 * 把后端「原因码: 详情」拆开并附上界面提示。
 * HOST_VERSION_MISMATCH：说明书 hostVersion 不接纳当前宿主代际。
 */
function formatPluginError(raw) {
  const text = String(raw || '').trim()
  if (!text) return ''
  const m = text.match(/^([A-Z][A-Z0-9_]+)\s*:\s*(.*)$/s)
  if (!m) return text
  const code = m[1]
  const detail = (m[2] || '').trim()
  const hints = {
    GATE_DENIED: '请先在环境里打开「允许还原」总闸',
    CLI_UNREACHABLE: '被测端工具探活失败，请检查 CLI/代理是否安装并可连库',
    UI_SLOT_MUTEX: '同环境 UI 槽位已被其他插件占用',
    PROVIDER_NOT_FOUND: '插件未启用或不存在',
    PROJECT_MOUNT_REQUIRED: '请先在插件管理中完成挂载（如 bindAlias）',
    CONFIG_SCHEMA_INVALID: '环境配置未通过校验',
    // 宿主代际不兼容：引导换兼容包
    HOST_VERSION_MISMATCH: '请安装与当前质衡契约代际兼容的插件包后再启用或调用',
  }
  const hint = hints[code]
  if (hint && detail) return `${code}：${detail}（${hint}）`
  if (hint) return `${code}：${hint}`
  return detail ? `${code}：${detail}` : code
}

function remoteCtx(item) {
  return {
    pluginId: item.pluginId,
    envId: props.envId,
    config: parseJson(item.configJson),
    invoke: (capability, args = {}) =>
      invokeEnvPlugin(props.envId, { pluginId: item.pluginId, capability, args }),
  }
}

function parseJson(text) {
  if (!text) return {}
  try {
    return JSON.parse(text) || {}
  } catch {
    return {}
  }
}

/**
 * 重拉本环境插件列表（强制取最新并写回共享缓存）。
 * changed=true 表示刚启停过，同时通知画布等订阅方。
 */
async function reload({ changed = false } = {}) {
  if (!props.envId) return
  loading.value = true
  errorText.value = ''
  try {
    const { env: list } = changed
      ? await pluginEnvUi.refresh(props.envId)
      : await pluginEnvUi.load(props.envId, { force: true })
    items.value = list
    // 重新加载插件列表时清掉上次检查结果，避免继续显示已经过期的版本对照
    for (const key of Object.keys(versionResults)) {
      delete versionResults[key]
    }
    for (const item of list) {
      // 服务端已存 config 灌入表单草稿，供编辑或只读展示
      draftConfigs[item.pluginId] = parseJson(item.configJson)
      if (!item.enabled) openPanels[item.pluginId] = null
    }
  } catch (e) {
    errorText.value = e?.message || '加载插件失败'
    items.value = []
  } finally {
    loading.value = false
  }
}

async function onToggle(item, val) {
  if (props.readonly || !props.envId) return
  if (val && isHostIncompatible(item)) {
    proxy?.$modal?.msgWarning?.('本包与当前质衡契约代际不兼容，无法启用')
    return
  }
  if (val && enableBlocked(item)) {
    proxy?.$modal?.msgWarning?.('请先保存环境（含允许还原）')
    return
  }
  busyId.value = item.pluginId
  itemErrors[item.pluginId] = ''
  try {
    if (val) {
      // 把 Schema 表单当前值作为启用配置提交；服务端再做 Schema 校验
      const configJson = JSON.stringify(draftConfigs[item.pluginId] || {})
      const res = await enableEnvPlugin(props.envId, { pluginId: item.pluginId, configJson })
      if (res?.code !== undefined && res.code !== 200) {
        itemErrors[item.pluginId] = formatPluginError(res.msg) || '启用失败'
        return
      }
      proxy?.$modal?.msgSuccess?.(`已启用 ${item.displayName || item.pluginId}`)
    } else {
      await disableEnvPlugin(props.envId, { pluginId: item.pluginId })
      openPanels[item.pluginId] = null
      proxy?.$modal?.msgSuccess?.(`已停用 ${item.displayName || item.pluginId}`)
    }
    await reload({ changed: true })
  } catch (e) {
    itemErrors[item.pluginId] = formatPluginError(e?.message) || '操作失败'
  } finally {
    busyId.value = ''
  }
}

function openAction(item, action) {
  // action 显式声明 panel（如 invoke-table）时优先，避免被远程 panel.entry 盖住
  if (action?.panel === 'invoke-table' || action?.panel === 'table') {
    const enriched = { ...action }
    if (action.capability === 'seed.list') {
      enriched.listKey = 'scenarios'
      enriched.idField = 'id'
      enriched.columns = [
        { prop: 'id', label: 'scenarioId', minWidth: 100 },
        { prop: 'name', label: '名称', minWidth: 160 },
        { prop: 'file', label: '文件', minWidth: 220 },
      ]
    } else if (action.capability === 'list') {
      enriched.listKey = 'saves'
      enriched.idField = 'saveId'
      enriched.columns = [
        { prop: 'saveId', label: 'saveId', minWidth: 220 },
        { prop: 'runId', label: 'runId', minWidth: 120 },
        { prop: 'createdAt', label: '创建时间', minWidth: 168 },
      ]
    }
    openPanels[item.pluginId] = enriched
    return
  }
  if (panelEntry(item)) {
    openPanels[item.pluginId] = 'remote'
    return
  }
  openPanels[item.pluginId] = action
}

async function onPing(item) {
  pingBusy.value = item.pluginId
  try {
    const res = await pingSutPushAgent(props.envId)
    if (res?.data?.reachable) {
      proxy?.$modal?.msgSuccess?.(`可达 ${res.data.version || ''}`.trim())
    } else {
      proxy?.$modal?.msgWarning?.(res?.data?.message || '不可达')
    }
  } catch (e) {
    itemErrors[item.pluginId] = e?.message || '探活失败'
  } finally {
    pingBusy.value = ''
  }
}

async function onPushInstall(item, productId) {
  pushBusy.value = productId
  try {
    const res = await sutPushInstall(props.envId, { productId })
    if (res?.code !== undefined && res.code !== 200) {
      itemErrors[item.pluginId] = res.msg || '推送失败'
      return
    }
    proxy?.$modal?.msgSuccess?.(`已推送 ${productId}`)
    // 推送成功后立刻再检查一次，确认被测端 CLI 是否已经升到当前包版本
    if (item.hasCli) {
      await onCheckVersion(item)
    }
  } catch (e) {
    itemErrors[item.pluginId] = e?.message || '推送失败'
  } finally {
    pushBusy.value = ''
  }
}

async function onPushBind(item) {
  bindBusy.value = true
  try {
    const productId = item.pushProducts?.[0]?.productId
    const res = await sutPushBind(props.envId, { productId })
    if (res?.code !== undefined && res.code !== 200) {
      itemErrors[item.pluginId] = res.msg || '写入 bind 失败'
      return
    }
    proxy?.$modal?.msgSuccess?.('已写入 bind')
  } catch (e) {
    itemErrors[item.pluginId] = e?.message || '写入 bind 失败'
  } finally {
    bindBusy.value = false
  }
}

/** 插件已启用、宿主兼容，并且声明了推送制品时，卡片上才会出现推送安装按钮。 */
function pushVisible(item) {
  return isRuntimeActive(item) && Array.isArray(item.pushProducts) && item.pushProducts.length > 0
}

/** 根据最近一次检查结果，生成该卡片的升级引导；推送按钮是否可见会影响引导文字。 */
function upgradeGuide(item) {
  return cliVersionUpgradeGuide(versionResults[item.pluginId], {
    pushVisible: pushVisible(item),
    providesExecChannel: !!item.providesExecChannel,
  })
}

/**
 * 请求后端探活该插件的 CLI，并把对照结果写到这张卡片上。
 * 每个插件单独记录检查中状态，同时检查多个插件时互不影响。
 * 请求失败或没有返回数据时，卡片显示不可达及失败原因。
 */
async function onCheckVersion(item) {
  if (!props.envId || !item?.pluginId) return
  versionBusy[item.pluginId] = true
  try {
    const res = await checkPluginCliVersion(props.envId, item.pluginId)
    versionResults[item.pluginId] = res?.data || unreachableVersion(item, '版本检查没有返回结果')
  } catch (e) {
    versionResults[item.pluginId] = unreachableVersion(item, formatPluginError(e?.message) || '版本检查失败')
  } finally {
    delete versionBusy[item.pluginId]
  }
}

/** 构造检查失败时的卡片结果，保留包版本，状态固定为不可达。 */
function unreachableVersion(item, message) {
  return {
    status: 'UNREACHABLE',
    packageVersion: item.version,
    message,
  }
}

watch(
  () => props.envId,
  () => reload(),
  { immediate: true },
)

defineExpose({ reload })
</script>

<style scoped>
.plugin-env-section__alert {
  margin-bottom: 8px;
}
.plugin-env-card {
  border-top: 1px solid var(--el-border-color-lighter);
  padding: 12px 0;
}
.plugin-env-card__head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}
.plugin-env-card__title {
  font-weight: 600;
  display: flex;
  gap: 8px;
  align-items: center;
}
.plugin-env-card__hint {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.plugin-env-card__host-warn {
  margin: 6px 0 0;
  font-size: 12px;
}
/* 版本检查按钮和结果提示排在同一行，空间不够时换行 */
.plugin-env-card__version {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}
/* 检查结果提示占据按钮右侧剩余宽度 */
.plugin-env-card__version-result {
  flex: 1 1 320px;
}
/* 升级引导接在结果主句后面，字重与主句区分开 */
.plugin-env-card__upgrade {
  margin-left: 4px;
  font-weight: 400;
}
.plugin-env-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
</style>
