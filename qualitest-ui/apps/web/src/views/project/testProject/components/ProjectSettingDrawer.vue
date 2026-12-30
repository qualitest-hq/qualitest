<template>
  <el-drawer
      v-model="visible"
      :title="drawerTitle"
      class="project-setting-drawer"
      destroy-on-close
      direction="rtl"
      size="560px"
      @opened="$emit('opened')"
  >
    <div v-loading="settingLoading" class="project-setting">
      <section v-if="showHttpTransportSetting && settingContext !== null" class="project-setting__card">
        <header class="project-setting__card-head">
          <h3 class="project-setting__card-title">API 调试发送</h3>
          <p class="project-setting__card-desc">
            本项目接口调试台走浏览器直连或经质衡后端转发（团队共享）。
          </p>
        </header>
        <el-tooltip
            :disabled="forwardAvailable"
            content="需配置 VITE_HTTP_FORWARD_API 并实现 Java 转发接口"
            placement="top"
        >
          <el-segmented
              v-model="httpTransport"
              :disabled="!canEditProject || transportSaving"
              :options="transportOptions"
              block
              class="project-setting__segmented"
              @change="saveDebugHttpTransport"
          />
        </el-tooltip>
        <p class="project-setting__hint">
          服务端代理适用于规避浏览器 CORS；未配置转发接口时仅可使用浏览器直连。
        </p>
      </section>

      <!-- 流检查：按码配置 ERROR / WARNING / OFF；ERROR 拦 Run -->
      <section v-if="settingContext !== null" class="project-setting__card">
        <header class="project-setting__card-head">
          <h3 class="project-setting__card-title">流检查</h3>
          <p class="project-setting__card-desc">
            按团队风格配置检查严重性。ERROR 开跑硬拦；WARNING 仅画布提示；OFF 关闭。
            locked 项不可关闭或降级。
          </p>
        </header>
        <div v-loading="inspectionLoading" class="project-setting__inspection-list">
          <div
              v-for="group in inspectionGroups"
              :key="group.key"
              class="project-setting__inspection-group"
          >
            <div class="project-setting__inspection-group-title">{{ group.label }}</div>
            <div
                v-for="item in group.items"
                :key="item.code"
                class="project-setting__inspection-row"
            >
              <div class="project-setting__inspection-meta">
                <strong>{{ item.name || item.code }}</strong>
                <span class="project-setting__hint">{{ item.code }}</span>
              </div>
              <el-select
                  v-model="inspectionDraft[item.code]"
                  :disabled="!canEditProject || item.locked"
                  size="small"
                  style="width: 120px"
              >
                <el-option label="错误" value="ERROR" />
                <el-option label="警告" value="WARNING" />
                <el-option label="关闭" value="OFF" />
              </el-select>
            </div>
          </div>
          <p v-if="!inspectionLoading && !inspectionItems.length" class="project-setting__hint">
            暂无检查项
          </p>
        </div>
        <div v-if="canEditProject" class="project-setting__auth-toolbar" style="margin-top: 12px">
          <el-button
              :loading="inspectionSaving"
              size="small"
              type="primary"
              @click="saveInspectionProfile"
          >
            保存流检查
          </el-button>
          <el-button size="small" :loading="inspectionLoading" @click="loadFlowInspections">
            刷新
          </el-button>
        </div>
      </section>

      <template v-if="settingContext !== null">
        <section class="project-setting__card">
          <header class="project-setting__card-head">
            <h3 class="project-setting__card-title">多端鉴权</h3>
            <p class="project-setting__card-desc">
              按端维护托管头与业务响应约定；接口按路径前缀最长命中所属端。是否免登由接口自身的请求鉴权决定，
              在接口库编辑。路径前缀禁止写 <code>/</code>。
            </p>
          </header>

          <el-alert
              v-if="authForm.needsAuthTemplateHint"
              class="project-setting__auth-hint"
              show-icon
              title="已配置端但项目接口库为空，可从项目模板添加，补齐登录 / 注册 / 验证码等接口。"
              type="warning"
              :closable="false"
          />

          <div v-if="canEditProject" class="project-setting__auth-toolbar">
            <el-button :loading="templateApplying" size="small" type="primary" @click="openTemplatePicker">
              从项目模板添加
            </el-button>
            <el-button
              v-hasPermi="['project:testProjectTemplate:add']"
              size="small"
              @click="saveAsTemplateVisible = true"
            >
              另存为项目模板
            </el-button>
            <el-button size="small" @click="addAuthProfile">手动添加端</el-button>
          </div>

          <el-collapse v-if="authForm.profiles.length" v-model="authCollapseNames" class="project-setting__auth-collapse">
            <el-collapse-item
                v-for="(row, idx) in authForm.profiles"
                :key="'auth-p-' + idx"
                :name="String(idx)"
            >
              <template #title>
                <span class="project-setting__auth-collapse-title">
                  {{ row.name || row.id || `端 ${idx + 1}` }}
                </span>
                <el-button
                    v-if="canEditProject"
                    class="project-setting__auth-remove"
                    link
                    size="small"
                    type="danger"
                    @click.stop="removeAuthProfile(idx)"
                >
                  删除
                </el-button>
              </template>
              <div class="project-setting__conv-grid">
                <div class="project-setting__conv-field">
                  <label>端 ID</label>
                  <el-input v-model="row.id" maxlength="64" placeholder="如 clientBearer" />
                </div>
                <div class="project-setting__conv-field">
                  <label>端名称</label>
                  <el-input v-model="row.name" maxlength="64" placeholder="如 管理端" />
                </div>
                <div class="project-setting__conv-field project-setting__conv-field--full">
                  <label>路径前缀（每行一条，禁止 /）</label>
                  <el-input
                      v-model="row.pathPrefixText"
                      :rows="2"
                      placeholder="/api/"
                      type="textarea"
                  />
                </div>
                <div class="project-setting__conv-field">
                  <label>托管头名称</label>
                  <el-input v-model="row.headerName" placeholder="Authorization" />
                </div>
                <div class="project-setting__conv-field">
                  <label>托管头值模板</label>
                  <el-input v-model="row.valueTemplate" placeholder="Bearer {{asset.adminAuth.token}}" />
                </div>
                <div class="project-setting__conv-field project-setting__conv-field--full">
                  <label class="project-setting__conv-group">业务响应约定</label>
                </div>
                <div class="project-setting__conv-field">
                  <label>业务码字段</label>
                  <el-input v-model="row.codePath" placeholder="code" />
                </div>
                <div class="project-setting__conv-field">
                  <label>成功业务码（逗号分隔）</label>
                  <el-input v-model="row.successValuesText" placeholder="200 或 SUCCESS" />
                </div>
                <div class="project-setting__conv-field">
                  <label>消息字段</label>
                  <el-input v-model="row.messagePath" placeholder="msg" />
                </div>
                <div class="project-setting__conv-field">
                  <label>数据字段</label>
                  <el-input v-model="row.dataPath" placeholder="data" />
                </div>
              </div>
              <p class="project-setting__hint project-setting__hint--inline">
                该端下的接口及其请求鉴权（免登 / 跟随端鉴权 / 自定义鉴权头）请到接口库维护。
              </p>
            </el-collapse-item>
          </el-collapse>
          <div v-else class="project-setting__empty-box project-setting__empty-box--compact">
            尚未配置端，请从项目模板添加或手动添加
          </div>

          <pre class="project-setting__preview-block"><code>{{ authPreview }}</code></pre>
          <p class="project-setting__hint">
            从模板添加会追加端并把模板接口种子进接口库（已存在的不覆盖）；「保存多端鉴权」只更新端配置，不改接口。
          </p>

          <div v-if="canEditProject" class="project-setting__actions">
            <el-button :loading="authSaving" type="primary" @click="saveProjectAuth">
              保存多端鉴权
            </el-button>
          </div>
          <p v-else class="project-setting__hint">当前角色无项目编辑权限，多端鉴权只读。</p>
        </section>

        <el-dialog v-model="templatePickerVisible" append-to-body title="从项目模板添加" width="520px">
          <div class="project-setting__template-picker">
            <p class="project-setting__hint">
              勾选后追加到当前项目；同名端按名称跳过，接口库已有同方法同路径的接口不会覆盖。
            </p>
            <AuthTemplateCheckboxList
                v-model="selectedTemplateIds"
                :empty-size="64"
                :loading="templateLoading"
                :templates="enabledTemplates"
            />
          </div>
          <template #footer>
            <el-button @click="templatePickerVisible = false">取消</el-button>
            <el-button
                :disabled="!selectedTemplateIds.length"
                :loading="templateApplying"
                type="primary"
                @click="confirmApplyTemplates"
            >
              添加所选模板
            </el-button>
          </template>
        </el-dialog>

        <SaveAsAuthTemplateDialog
          v-if="resolveProjectId()"
          v-model:visible="saveAsTemplateVisible"
          :profiles="authForm.profiles"
          :test-project-id="resolveProjectId()"
        />

        <section class="project-setting__card">
          <header class="project-setting__card-head">
            <h3 class="project-setting__card-title">跑流并发</h3>
            <p class="project-setting__card-desc">
              并行允许多条同时跑；按环境串行时同一环境同时只跑一条，其余进入运行中心排队。
            </p>
          </header>
          <el-segmented
              v-model="runConcurrencyMode"
              :disabled="!canEditProject || concurrencySaving"
              :options="concurrencyOptions"
              block
              class="project-setting__segmented"
              @change="saveConcurrencyMode"
          />
        </section>

        <section class="project-setting__card">
          <header class="project-setting__card-head">
            <h3 class="project-setting__card-title">跑流策略</h3>
            <p class="project-setting__card-desc">
              暂停：关则输入节点直接失败，适合 CI。开放入站外联：仅影响匿名 HTTP 入站能否打外网。
            </p>
          </header>
          <div class="project-setting__switch-row">
            <span>允许暂停（Input 等人填表）</span>
            <el-switch
                v-model="allowPause"
                :disabled="!canEditProject || runPolicySaving"
                @change="(val) => saveRunPolicyFlag('allowPause', val)"
            />
          </div>
          <div class="project-setting__switch-row">
            <span>开放 HTTP 入站允许外联</span>
            <el-switch
                v-model="openHttpAllowExternal"
                :disabled="!canEditProject || runPolicySaving"
                @change="(val) => saveRunPolicyFlag('openHttpAllowExternal', val)"
            />
          </div>
        </section>

        <section v-if="canUseToken" class="project-setting__card">
          <header class="project-setting__card-head">
            <h3 class="project-setting__card-title">项目 Token</h3>
            <p class="project-setting__card-desc">
              供 IDEA 插件、Cursor MCP 等外部工具鉴权；刷新后旧 Token 立即失效。
            </p>
          </header>

          <div v-if="settingForm.projectToken" class="project-setting__token-box">
            <code class="project-setting__token-value">{{ settingForm.projectToken }}</code>
          </div>
          <div v-else class="project-setting__empty-box">
            <span>尚未生成 Token</span>
            <span class="project-setting__empty-sub">打开本页时将自动为有权成员生成</span>
          </div>

          <div class="project-setting__actions">
            <el-button
                v-copyText="settingForm.projectToken"
                v-copyText:callback="() => proxy.$modal.msgSuccess('Token 已复制')"
                :disabled="!settingForm.projectToken"
                type="primary"
            >
              <svg-icon class="project-setting__btn-icon" icon-class="clipboard"/>
              复制 Token
            </el-button>
            <el-button @click="$emit('refresh-token')">刷新 Token</el-button>
          </div>
        </section>

        <section v-if="canUseToken" class="project-setting__card">
          <header class="project-setting__card-head project-setting__card-head--row">
            <div>
              <h3 class="project-setting__card-title">Cursor MCP</h3>
              <p class="project-setting__card-desc">
                粘贴到 Cursor 的 <code>mcp.json</code>；工具范围由当前项目角色权限决定（可在「项目角色」中配置）。
              </p>
            </div>
            <el-button
                v-copyText="mcpConfigText"
                v-copyText:callback="() => proxy.$modal.msgSuccess('MCP 配置已复制')"
                :disabled="!settingForm.projectToken"
                link
                type="primary"
            >
              复制配置
            </el-button>
          </header>

          <pre
              v-if="settingForm.projectToken"
              class="project-setting__code-block"
          ><code>{{ mcpConfigText }}</code></pre>
          <div v-else class="project-setting__empty-box project-setting__empty-box--compact">
            请先生成项目 Token
          </div>

          <p class="project-setting__hint project-setting__hint--warn">
            含私密 Token，请勿提交到 git 或分享给无关人员。造流规程请点顶栏技能图标查看（支持 Cursor / 其它编辑器）。
          </p>
        </section>
      </template>

      <el-empty
          v-else
          class="project-setting__no-access"
          description="无法加载项目设置（非项目成员或无权限）"
          :image-size="72"
      />
    </div>
  </el-drawer>
</template>

<script setup>
/**
 * 项目设置侧栏。
 * 多端鉴权：按端维护路径前缀、托管头与业务响应约定（接口在接口库维护）；
 * 可从项目模板追加端（同名跳过）或另存为多端模板包；
 * API 调试传输、项目 Token、Cursor MCP 导出。
 * 保存多端鉴权看是否具备 project:edit；展示 Token 与 MCP 区看是否具备 token:use。
 * 判定直接读传入的权限列表，不另建 Set。
 */
import { computed, getCurrentInstance, reactive, ref, watch } from 'vue'
import { buildCursorMcpConfig } from '../utils/mcpClientConfig'
import {
  buildAuthProfilesPayload,
  emptyAuthForm,
  emptyProfileRow,
  formatAuthProfilesPreview,
  parseAuthProfiles,
} from '../utils/projectAuthProfiles'
import { applyAuthTemplates, getTestProject, updateTestProject } from '@/api/project/testProject'
import { hasProjectPerm } from '../utils/projectPerms'
import { normalizeDebugHttpTransport } from '../utils/debugHttpTransport'
import {
  listFlowInspections,
  saveFlowInspectionProfile,
} from '@/api/project/flowInspections'
import AuthTemplateCheckboxList from './AuthTemplateCheckboxList.vue'
import SaveAsAuthTemplateDialog from './SaveAsAuthTemplateDialog.vue'
import { toTemplateIds, useEnabledAuthTemplates } from '../composables/useEnabledAuthTemplates'

const visible = defineModel('visible', { type: Boolean, default: false })
const httpTransport = defineModel('httpTransport', { type: String, default: 'browser' })

const { proxy } = getCurrentInstance()

const props = defineProps({
  settingLoading: {
    type: Boolean,
    default: false,
  },
  settingForm: {
    type: Object,
    required: true,
  },
  settingContext: {
    type: Object,
    default: null,
  },
  /** 当前用户在本项目的权限编码列表。含 project:edit 才允许保存鉴权与调试发送方式；含 token:use 才显示 Token 与 MCP 区。 */
  perms: {
    type: Array,
    default: () => [],
  },
  showHttpTransportSetting: {
    type: Boolean,
    default: false,
  },
  forwardAvailable: {
    type: Boolean,
    default: false,
  },
  drawerTitle: {
    type: String,
    default: '项目设置',
  },
  testProjectId: {
    type: [String, Number],
    default: null,
  },
})

const emit = defineEmits(['opened', 'refresh-token', 'auth-changed'])

const authSaving = ref(false)
const authForm = reactive(emptyAuthForm())
const authCollapseNames = ref([])
const templatePickerVisible = ref(false)
const saveAsTemplateVisible = ref(false)
const templateApplying = ref(false)
const selectedTemplateIds = ref([])
const {
  templateLoading,
  enabledTemplates,
  loadEnabledTemplates,
} = useEnabledAuthTemplates()

/** 含 project:edit 时可保存多端鉴权配置 */
const canEditProject = computed(() => hasProjectPerm(props.perms, 'project:edit'))
/** 含 token:use 时展示项目 Token 与 Cursor MCP 配置区 */
const canUseToken = computed(() => hasProjectPerm(props.perms, 'token:use'))

const authPreview = computed(() => formatAuthProfilesPreview(authForm))

/** 项目跑流并发：serial_by_env 同环境同时只跑一条；parallel 可并行 */
const runConcurrencyMode = ref('serial_by_env')
/** 项目开关：允许 Input 暂停等人填表；缺省开 */
const allowPause = ref(true)
/** 项目开关：开放 HTTP 入站是否允许外联；缺省关。已登录跑流另看操作者是否具备 flow:external。 */
const openHttpAllowExternal = ref(false)
/** 跑流策略两开关任一保存中，避免连点 */
const runPolicySaving = ref(false)
const concurrencySaving = ref(false)
const transportSaving = ref(false)
/** 上次成功落库的调试发送方式，供保存失败回滚 */
const lastSavedTransport = ref('browser')
const concurrencyOptions = [
  { label: '按环境串行', value: 'serial_by_env' },
  { label: '并行', value: 'parallel' },
]

/** 流检查目录加载中 */
const inspectionLoading = ref(false)
/** 流检查覆盖保存中 */
const inspectionSaving = ref(false)
/** 服务端返回的检查目录 */
const inspectionItems = ref([])
/** 页面上的严重性草稿：诊断码 → ERROR|WARNING|OFF */
const inspectionDraft = reactive({})

/** 按插件 / 核心分类分组，供设置页列表渲染 */
const inspectionGroups = computed(() => {
  const map = new Map()
  for (const item of inspectionItems.value) {
    const pluginId = item.pluginId ? String(item.pluginId) : ''
    const key = pluginId || `core:${item.category || '核心'}`
    const label = pluginId
      ? `插件 · ${pluginId}`
      : String(item.category || '核心')
    if (!map.has(key)) {
      map.set(key, { key, label, items: [] })
    }
    map.get(key).items.push(item)
  }
  return [...map.values()]
})

/** 拉取目录并灌入草稿；锁定项固定为 ERROR */
function loadFlowInspections() {
  const pid = resolveProjectId()
  if (!pid) {
    inspectionItems.value = []
    return
  }
  inspectionLoading.value = true
  listFlowInspections(pid)
    .then((res) => {
      const list = Array.isArray(res?.data) ? res.data : []
      inspectionItems.value = list
      for (const key of Object.keys(inspectionDraft)) {
        delete inspectionDraft[key]
      }
      for (const item of list) {
        if (!item?.code) continue
        const sev = item.locked
          ? 'ERROR'
          : String(item.effectiveSeverity || item.defaultSeverity || 'ERROR').toUpperCase()
        inspectionDraft[item.code] = ['ERROR', 'WARNING', 'OFF'].includes(sev) ? sev : 'ERROR'
      }
    })
    .catch((err) => {
      inspectionItems.value = []
      proxy?.$modal?.msgError?.(err?.message || err?.msg || '加载流检查失败')
    })
    .finally(() => {
      inspectionLoading.value = false
    })
}

/**
 * 保存相对目录默认有变化的严重性覆盖。
 * 锁定项不提交；空覆盖表示恢复全部默认。
 */
function saveInspectionProfile() {
  const pid = resolveProjectId()
  if (!pid || !canEditProject.value) return
  const overrides = {}
  for (const item of inspectionItems.value) {
    if (!item?.code || item.locked) continue
    const draft = inspectionDraft[item.code]
    const def = String(item.defaultSeverity || 'ERROR').toUpperCase()
    if (draft && draft !== def) {
      overrides[item.code] = draft
    }
  }
  inspectionSaving.value = true
  saveFlowInspectionProfile(pid, overrides)
    .then((res) => {
      if (res.code === 200) {
        proxy?.$modal?.msgSuccess?.('流检查已保存')
        loadFlowInspections()
      } else {
        proxy?.$modal?.msgError?.(res.msg || '保存失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '保存失败'))
    .finally(() => {
      inspectionSaving.value = false
    })
}

function resolveProjectId() {
  return props.testProjectId || props.settingForm?.testProjectId
}

/**
 * 保存跑流策略开关到项目。
 * field 为 allowPause 或 openHttpAllowExternal；失败时把开关拨回原值。
 */
function saveRunPolicyFlag(field, val) {
  if (!canEditProject.value) return
  const pid = resolveProjectId()
  if (!pid) return
  const target = field === 'allowPause' ? allowPause : openHttpAllowExternal
  runPolicySaving.value = true
  updateTestProject({ testProjectId: pid, [field]: !!val })
    .then((res) => {
      if (res.code === 200) {
        target.value = !!val
        proxy?.$modal?.msgSuccess?.('已保存')
      } else {
        target.value = !val
        proxy?.$modal?.msgError?.(res.msg || '保存失败')
      }
    })
    .catch((err) => {
      target.value = !val
      proxy?.$modal?.msgError?.(err?.message || err?.msg || '保存失败')
    })
    .finally(() => {
      runPolicySaving.value = false
    })
}

/** 保存跑流并发模式到项目字段 runConcurrencyMode */
function saveConcurrencyMode(mode) {
  if (!canEditProject.value) {
    return
  }
  const pid = resolveProjectId()
  if (!pid) {
    return
  }
  const next = mode || runConcurrencyMode.value || 'serial_by_env'
  concurrencySaving.value = true
  updateTestProject({ testProjectId: pid, runConcurrencyMode: next })
    .then((res) => {
      if (res.code === 200) {
        runConcurrencyMode.value = next
        proxy?.$modal?.msgSuccess?.('跑流并发已保存')
      } else {
        proxy?.$modal?.msgError?.(res.msg || '保存失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '保存失败'))
    .finally(() => {
      concurrencySaving.value = false
    })
}

/** 保存接口调试发送方式到项目字段 debugHttpTransport */
function saveDebugHttpTransport(mode) {
  if (!canEditProject.value) {
    httpTransport.value = lastSavedTransport.value
    return
  }
  const pid = resolveProjectId()
  if (!pid) {
    return
  }
  const next = normalizeDebugHttpTransport(mode)
  const prev = lastSavedTransport.value
  if (next === prev) {
    return
  }
  transportSaving.value = true
  updateTestProject({ testProjectId: pid, debugHttpTransport: next })
    .then((res) => {
      if (res.code === 200) {
        httpTransport.value = next
        lastSavedTransport.value = next
        proxy?.$modal?.msgSuccess?.('调试发送方式已保存')
      } else {
        httpTransport.value = prev
        proxy?.$modal?.msgError?.(res.msg || '保存失败')
      }
    })
    .catch((err) => {
      httpTransport.value = prev
      proxy?.$modal?.msgError?.(err?.message || err?.msg || '保存失败')
    })
    .finally(() => {
      transportSaving.value = false
    })
}

function syncAuthCollapse() {
  authCollapseNames.value = authForm.profiles.map((_, i) => String(i))
}

function applyAuthForm(next) {
  authForm.profiles = Array.isArray(next.profiles) ? next.profiles.map((p) => ({ ...p })) : []
  authForm.needsAuthTemplateHint = !!next.needsAuthTemplateHint
  syncAuthCollapse()
}

/** 打开抽屉后：流检查、多端鉴权等一并拉取 */
function loadProjectSettings() {
  const pid = resolveProjectId()
  if (!pid) {
    applyAuthForm(emptyAuthForm())
    return
  }
  loadFlowInspections()
  getTestProject(pid)
    .then((res) => {
      applyAuthForm(parseAuthProfiles(res.data?.authProfiles, {
        needsAuthTemplateHint: res.data?.needsAuthTemplateHint,
      }))
      const mode = res.data?.runConcurrencyMode
      runConcurrencyMode.value = mode === 'parallel' ? 'parallel' : 'serial_by_env'
      // 跑流策略：缺省允许暂停；开放入站外联缺省关
      allowPause.value = res.data?.allowPause !== false
      openHttpAllowExternal.value = res.data?.openHttpAllowExternal === true
      const transport = normalizeDebugHttpTransport(res.data?.debugHttpTransport)
      httpTransport.value = transport
      lastSavedTransport.value = transport
    })
    .catch(() => {
      applyAuthForm(emptyAuthForm())
      runConcurrencyMode.value = 'serial_by_env'
      allowPause.value = true
      openHttpAllowExternal.value = false
      httpTransport.value = 'browser'
      lastSavedTransport.value = 'browser'
    })
}

function openTemplatePicker() {
  selectedTemplateIds.value = []
  templatePickerVisible.value = true
  loadEnabledTemplates()
}

function confirmApplyTemplates() {
  const pid = resolveProjectId()
  if (!pid) {
    proxy?.$modal?.msgError?.('缺少项目 ID')
    return
  }
  const templateIds = toTemplateIds(selectedTemplateIds.value)
  if (!templateIds.length) {
    proxy?.$modal?.msgWarning?.('请至少选择一个模板')
    return
  }
  templateApplying.value = true
  applyAuthTemplates(pid, templateIds)
    .then((res) => {
      if (res.code === 200) {
        // data 为服务端非致命提示（如插件包未登记仍已写挂载）；有则警告展示，无则成功提示
        const warnings = Array.isArray(res.data) ? res.data.filter(Boolean) : []
        if (warnings.length) {
          proxy?.$modal?.msgWarning?.(warnings.join('\n'))
        } else {
          proxy?.$modal?.msgSuccess?.('模板已添加到项目')
        }
        templatePickerVisible.value = false
        loadProjectSettings()
        emit('auth-changed')
      } else {
        proxy?.$modal?.msgError?.(res.msg || '添加失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '添加失败'))
    .finally(() => {
      templateApplying.value = false
    })
}

watch(
  () => [visible.value, props.settingContext, props.testProjectId],
  () => {
    if (visible.value && props.settingContext !== null) {
      loadProjectSettings()
    }
  },
)

function addAuthProfile() {
  authForm.profiles.push(emptyProfileRow())
  syncAuthCollapse()
}

function removeAuthProfile(idx) {
  authForm.profiles.splice(idx, 1)
  syncAuthCollapse()
}

/** 把设置页多端表单组装为 auth_profiles JSON 数组并调用 updateTestProject 落库 */
function saveProjectAuth() {
  if (!canEditProject.value) {
    proxy?.$modal?.msgError?.('当前角色无项目编辑权限')
    return
  }
  const pid = resolveProjectId()
  if (!pid) {
    proxy?.$modal?.msgError?.('缺少项目 ID')
    return
  }
  let authProfiles
  try {
    authProfiles = buildAuthProfilesPayload(authForm)
  } catch (e) {
    proxy?.$modal?.msgError?.(e.message || '鉴权配置无效')
    return
  }
  authSaving.value = true
  updateTestProject({ testProjectId: pid, authProfiles })
    .then((res) => {
      if (res.code === 200) {
        proxy?.$modal?.msgSuccess?.('项目鉴权已保存')
        loadProjectSettings()
        emit('auth-changed')
      } else {
        proxy?.$modal?.msgError?.(res.msg || '保存失败')
      }
    })
    .catch((err) => proxy?.$modal?.msgError?.(err?.message || err?.msg || '保存失败'))
    .finally(() => {
      authSaving.value = false
    })
}

const transportOptions = computed(() => [
  { label: '浏览器直连', value: 'browser' },
  {
    label: '服务端代理',
    value: 'browser-java-forward',
    disabled: !props.forwardAvailable,
  },
])

const mcpConfigText = computed(() => {
  if (!props.settingForm?.projectToken) {
    return ''
  }
  return buildCursorMcpConfig(props.settingForm.projectToken)
})
</script>

<style lang="scss" scoped>
.project-setting {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 100%;
  padding: 4px 2px 24px;
}

.project-setting__card {
  padding: 16px 18px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-bg-color);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}

.project-setting__card-head {
  margin-bottom: 14px;

  &--row {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 12px;
  }
}

.project-setting__card-title {
  margin: 0 0 6px;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.35;
  color: var(--el-text-color-primary);
}

.project-setting__card-desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: var(--el-text-color-secondary);

  code {
    padding: 1px 5px;
    border-radius: 4px;
    font-family: ui-monospace, 'Cascadia Code', 'Courier New', monospace;
    font-size: 11px;
    color: var(--el-text-color-regular);
    background: var(--el-fill-color-light);
  }
}

.project-setting__segmented {
  width: 100%;

  :deep(.el-segmented__item) {
    flex: 1;
  }
}

.project-setting__switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.project-setting__hint {
  margin: 12px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);

  &--warn {
    margin-top: 10px;
    margin-bottom: 0;
    color: var(--el-color-warning-dark-2);
  }
}

.project-setting__token-box {
  padding: 12px 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
  overflow-x: auto;
}

.project-setting__token-value {
  display: block;
  font-family: ui-monospace, 'Cascadia Code', 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.5;
  word-break: break-all;
  color: var(--el-text-color-primary);
  white-space: pre-wrap;
}

.project-setting__code-block {
  margin: 0;
  padding: 14px 16px;
  max-height: 240px;
  overflow: auto;
  border-radius: 8px;
  background: #1e293b;
  color: #e2e8f0;
  font-family: ui-monospace, 'Cascadia Code', 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.55;
  tab-size: 2;

  code {
    font-family: inherit;
    white-space: pre;
  }
}

.project-setting__empty-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 72px;
  padding: 16px;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-blank);

  &--compact {
    min-height: 56px;
    padding: 12px;
  }
}

.project-setting__empty-sub {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.project-setting__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 14px;

  &--flush-top {
    margin-top: 0;
  }
}

.project-setting__mcp-list {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.project-setting__mcp-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  padding: 10px 12px;
  background: var(--el-fill-color-blank);

  & + & {
    border-top: 1px solid var(--el-border-color-lighter);
  }
}

.project-setting__mcp-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.project-setting__mcp-name {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
  color: var(--el-text-color-primary);
}

.project-setting__mcp-sub {
  font-size: 12px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
}

.project-setting__mcp-controls {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}

.project-setting__conv-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.project-setting__conv-field {
  display: flex;
  flex-direction: column;
  gap: 6px;

  label {
    font-size: 12px;
    color: var(--el-text-color-secondary);
  }

  &--full {
    grid-column: 1 / -1;
  }
}

.project-setting__auth-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.project-setting__auth-hint {
  margin-bottom: 12px;
}

.project-setting__conv-field label.project-setting__conv-group {
  margin-top: 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.project-setting__hint--inline {
  margin-top: 10px;
  margin-bottom: 0;
}

.project-setting__template-picker {
  min-height: 120px;
}

.project-setting__auth-collapse {
  border: none;

  :deep(.el-collapse-item__header) {
    height: auto;
    min-height: 40px;
    padding: 0 4px;
    line-height: 1.4;
  }

  :deep(.el-collapse-item__wrap) {
    border-bottom: none;
  }

  :deep(.el-collapse-item__content) {
    padding: 8px 4px 12px;
  }
}

.project-setting__auth-collapse-title {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  font-weight: 500;
}

.project-setting__auth-remove {
  margin-right: 8px;
}

.project-setting__inspection-group {
  margin-bottom: 12px;
}

.project-setting__inspection-group-title {
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}

.project-setting__inspection-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-bottom: 1px solid var(--el-border-color-extra-light);
}

.project-setting__inspection-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;

  strong {
    font-size: 13px;
    font-weight: 500;
  }
}

.project-setting__preview-block {
  margin: 14px 0 0;
  padding: 12px 14px;
  max-height: 160px;
  overflow: auto;
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
  color: var(--el-text-color-regular);
  font-family: ui-monospace, 'Cascadia Code', 'Courier New', monospace;
  font-size: 11px;
  line-height: 1.5;

  code {
    font-family: inherit;
    white-space: pre;
  }
}

.project-setting__btn-icon {
  margin-right: 4px;
}

.project-setting__no-access {
  padding: 32px 0;
}
</style>

<style lang="scss">
.project-setting-drawer {
  .el-drawer__header {
    margin-bottom: 0;
    padding: 18px 20px 14px;
    border-bottom: 1px solid var(--el-border-color-lighter);
  }

  .el-drawer__title {
    font-size: 16px;
    font-weight: 600;
    color: var(--el-text-color-primary);
  }

  .el-drawer__body {
    padding: 16px 18px 20px;
    background: var(--el-fill-color-blank);
  }
}
</style>
