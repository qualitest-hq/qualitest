<template>
  <div class="app-container">
    <el-form
      v-show="showSearch"
      ref="queryRef"
      :inline="true"
      :model="queryParams"
      label-width="80px"
    >
      <el-form-item label="模板名称" prop="templateName">
        <el-input
          v-model="queryParams.templateName"
          clearable
          placeholder="模糊搜索"
          style="width: 180px"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="启用状态" prop="enableStatus">
        <el-select
          v-model="queryParams.enableStatus"
          clearable
          placeholder="全部"
          style="width: 120px"
        >
          <el-option
            v-for="item in enableStatusOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button icon="Search" type="primary" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button
          v-hasPermi="['project:testProjectTemplate:add']"
          icon="Plus"
          plain
          type="primary"
          @click="handleAdd"
        >新增</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          v-hasPermi="['project:testProjectTemplate:add']"
          icon="Upload"
          plain
          type="primary"
          @click="openImportDialog"
        >导入</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          v-hasPermi="['project:testProjectTemplate:export']"
          icon="Download"
          plain
          type="warning"
          @click="handleExport"
        >导出</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          v-hasPermi="['project:testProjectTemplate:edit']"
          :disabled="single"
          icon="Edit"
          plain
          type="success"
          @click="handleUpdate()"
        >修改</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          v-hasPermi="['project:testProjectTemplate:remove']"
          :disabled="multiple"
          icon="Delete"
          plain
          type="danger"
          @click="handleDelete()"
        >删除</el-button>
      </el-col>
      <right-toolbar v-model:showSearch="showSearch" :columns="columns" @queryTable="getList" />
    </el-row>

    <el-table
      v-loading="loading"
      :data="templateList"
      row-key="testProjectTemplateId"
      @selection-change="handleSelectionChange"
    >
      <el-table-column align="center" type="selection" width="48" />
      <el-table-column
        v-if="columnVisible.templateName"
        key="templateName"
        label="模板名称"
        min-width="160"
        prop="templateName"
        show-overflow-tooltip
      >
        <template #default="scope">
          <span>{{ scope.row.templateName }}</span>
        </template>
      </el-table-column>
      <el-table-column
        v-if="columnVisible.pathPrefix"
        key="pathPrefix"
        label="路径前缀"
        min-width="120"
        show-overflow-tooltip
      >
        <template #default="scope">
          {{ formatPathPrefixSummary(scope.row.authProfiles) }}
        </template>
      </el-table-column>
      <el-table-column
        v-if="columnVisible.templateFlows"
        key="templateFlows"
        label="预制流"
        width="80"
        align="center"
      >
        <template #default="scope">
          {{ countJsonArray(scope.row.templateFlows) }}
        </template>
      </el-table-column>
      <el-table-column
        v-if="columnVisible.templatePrompts"
        key="templatePrompts"
        label="提示词"
        width="80"
        align="center"
      >
        <template #default="scope">
          {{ countJsonArray(scope.row.templatePrompts) }}
        </template>
      </el-table-column>
      <el-table-column
        v-if="columnVisible.enableStatus"
        align="center"
        key="enableStatus"
        label="启用"
        prop="enableStatus"
        width="80"
      >
        <template #default="scope">
          <dict-tag :options="enableStatusOptions" :value="scope.row.enableStatus" />
        </template>
      </el-table-column>
      <el-table-column
        v-if="columnVisible.sortNum"
        align="center"
        key="sortNum"
        label="排序"
        prop="sortNum"
        width="72"
      />
      <el-table-column
        v-if="columnVisible.remark"
        key="remark"
        label="备注"
        min-width="120"
        prop="remark"
        show-overflow-tooltip
      />
      <el-table-column
        v-if="columnVisible.updateTime"
        align="center"
        key="updateTime"
        label="更新时间"
        prop="updateTime"
        width="160"
      />
      <el-table-column align="center" class-name="small-padding fixed-width" label="操作" width="260">
        <template #default="scope">
          <el-button
            v-hasPermi="['project:testProjectTemplate:query']"
            icon="View"
            link
            type="primary"
            @click="handleView(scope.row)"
          >查看</el-button>
          <el-button
            v-hasPermi="['project:testProjectTemplate:edit']"
            icon="Edit"
            link
            type="primary"
            @click="handleUpdate(scope.row)"
          >修改</el-button>
          <el-button
            v-hasPermi="['project:testProjectTemplate:query']"
            icon="Download"
            link
            type="primary"
            @click="handleExportTemplate(scope.row)"
          >导出</el-button>
          <el-button
            v-hasPermi="['project:testProjectTemplate:add']"
            icon="CopyDocument"
            link
            type="primary"
            @click="handleClone(scope.row)"
          >克隆</el-button>
          <el-button
            v-hasPermi="['project:testProjectTemplate:remove']"
            icon="Delete"
            link
            type="danger"
            @click="handleDelete(scope.row)"
          >删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination
      v-show="total > 0"
      v-model:limit="queryParams.pageSize"
      v-model:page="queryParams.pageNum"
      :total="total"
      @pagination="getList"
    />

    <el-drawer
      v-model="open"
      :title="title"
      append-to-body
      class="test-project-template-drawer"
      destroy-on-close
      size="72vw"
    >
      <el-alert
        v-if="isReadonlyForm"
        :closable="false"
        class="tpl-readonly-alert"
        show-icon
        title="当前为查看模式，内容只读。"
        type="info"
      />
      <el-form
        ref="templateRef"
        :model="form"
        :rules="rules"
        class="tpl-drawer-form"
        label-width="108px"
      >
        <div class="tpl-prefab-section">
          <div class="tpl-prefab-section__head">
            <span class="tpl-prefab-section__title">基本信息</span>
          </div>
          <div class="tpl-prefab-section__body">
            <el-descriptions
              v-if="isReadonlyForm"
              :column="2"
              border
              class="tpl-prefab-section__desc"
              size="small"
            >
              <el-descriptions-item label="模板名称">{{ form.templateName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="启用状态">{{ enableStatusLabel(form.enableStatus) }}</el-descriptions-item>
              <el-descriptions-item label="排序">{{ form.sortNum ?? '—' }}</el-descriptions-item>
              <el-descriptions-item label="备注">
                <span class="tpl-readonly-multiline">{{ form.remark || '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>
            <el-row v-else :gutter="16">
          <el-col :span="12">
            <el-form-item label="模板名称" prop="templateName">
              <el-input
                v-model="form.templateName"
                maxlength="100"
                placeholder="勾选进项目后作为端名称"
                show-word-limit
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="启用状态" prop="enableStatus">
              <el-radio-group v-model="form.enableStatus">
                <el-radio
                  v-for="item in enableStatusOptions"
                  :key="item.value"
                  :value="item.value"
                >{{ item.label }}</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="排序" prop="sortNum">
              <el-input-number
                v-model="form.sortNum"
                :min="0"
                controls-position="right"
              />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注" prop="remark">
              <el-input
                v-model="form.remark"
                :rows="2"
                maxlength="256"
                placeholder="可选"
                type="textarea"
              />
            </el-form-item>
          </el-col>
        </el-row>
          </div>
        </div>

        <div class="tpl-prefab-section">
          <div class="tpl-prefab-section__head">
            <span class="tpl-prefab-section__title">端鉴权</span>
            <el-button
              v-if="!isReadonlyForm"
              size="small"
              @click="addAuthProfileRow"
            >
              添加端
            </el-button>
          </div>
          <div class="tpl-prefab-section__body">
            <p class="tpl-prefab-section__hint">
              一份模板可含多端；勾选进项目时按端名称追加到「多端鉴权」。托管头可留空，由预制登录流的抽取规则派生。
            </p>
            <el-collapse v-model="authCollapseNames" class="tpl-auth-collapse">
              <el-collapse-item
                v-for="(row, idx) in form.authProfiles"
                :key="'tpl-auth-' + idx"
                :name="String(idx)"
              >
                <template #title>
                  <span>{{ row.name || form.templateName || `端 ${idx + 1}` }}</span>
                  <el-button
                    v-if="!isReadonlyForm && form.authProfiles.length > 1"
                    class="tpl-auth-remove"
                    link
                    size="small"
                    type="danger"
                    @click.stop="removeAuthProfileRow(idx)"
                  >
                    删除
                  </el-button>
                </template>
                <el-descriptions
                  v-if="isReadonlyForm"
                  :column="2"
                  border
                  class="tpl-prefab-section__desc"
                  size="small"
                >
                  <el-descriptions-item label="端名称">{{ row.name || form.templateName || '—' }}</el-descriptions-item>
                  <el-descriptions-item label="路径前缀">
                    <span class="tpl-readonly-multiline">{{ row.pathPrefixText || '—' }}</span>
                  </el-descriptions-item>
                  <el-descriptions-item label="托管头名称">{{ row.headerName || '—' }}</el-descriptions-item>
                  <el-descriptions-item label="托管头值模板">{{ row.headerValueTemplate || '—' }}</el-descriptions-item>
                  <el-descriptions-item label="业务码字段">{{ row.codePath || '—' }}</el-descriptions-item>
                  <el-descriptions-item label="成功业务码">{{ row.successValuesText || '—' }}</el-descriptions-item>
                  <el-descriptions-item label="消息字段">{{ row.messagePath || '—' }}</el-descriptions-item>
                  <el-descriptions-item label="数据字段">{{ row.dataPath || '—' }}</el-descriptions-item>
                </el-descriptions>
                <el-row v-else :gutter="16">
                  <el-col :span="12">
                    <el-form-item label="端名称">
                      <el-input
                        v-model="row.name"
                        maxlength="64"
                        :placeholder="form.authProfiles.length > 1 ? '必填，如 管理端 Bearer' : '留空则用模板名称'"
                      />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="路径前缀">
                      <el-input
                        v-model="row.pathPrefixText"
                        :rows="2"
                        placeholder="每行一条，如 /api/；禁止单独 /"
                        type="textarea"
                      />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="托管头名称">
                      <el-input v-model="row.headerName" placeholder="如 Authorization；可留空" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="托管头值模板">
                      <el-input
                        v-model="row.headerValueTemplate"
                        placeholder="如 Bearer {{asset.adminAuth.token}}；可留空"
                      />
                    </el-form-item>
                  </el-col>
                  <el-col :span="24">
                    <div class="tpl-convention-title">业务响应约定</div>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="业务码字段">
                      <el-input v-model="row.codePath" placeholder="code" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="成功业务码">
                      <el-input v-model="row.successValuesText" placeholder="逗号分隔，如 200 或 SUCCESS" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="消息字段">
                      <el-input v-model="row.messagePath" placeholder="msg" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="数据字段">
                      <el-input v-model="row.dataPath" placeholder="data" />
                    </el-form-item>
                  </el-col>
                </el-row>
              </el-collapse-item>
            </el-collapse>
          </div>
        </div>

        <el-form-item prop="templateApis" class="tpl-apis-form-item" label-width="0">
          <PrefabricatedApiPanel
            ref="apiPanelRef"
            v-model="form.templateApis"
            :read-only="isReadonlyForm"
          />
        </el-form-item>
        <el-form-item class="tpl-apis-form-item" label-width="0">
          <PrefabricatedParamPanel
            v-model="form.templateAssets"
            :read-only="isReadonlyForm"
          />
        </el-form-item>
        <el-form-item class="tpl-apis-form-item" label-width="0">
          <PrefabricatedEnvPanel
            v-model="form.templateEnvs"
            :read-only="isReadonlyForm"
          />
        </el-form-item>
        <el-form-item class="tpl-apis-form-item" label-width="0">
          <PrefabricatedFlowPanel
            v-model="form.templateFlows"
            :read-only="isReadonlyForm"
            @open-canvas="handleOpenFlowCanvas"
          />
        </el-form-item>
        <el-form-item class="tpl-apis-form-item" label-width="0">
          <PrefabricatedPromptPanel
            v-model="form.templatePrompts"
            :read-only="isReadonlyForm"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="tpl-drawer-footer">
          <el-button
            v-if="isReadonlyForm"
            v-hasPermi="['project:testProjectTemplate:add']"
            type="primary"
            @click="handleCloneFromDialog"
          >克隆</el-button>
          <el-button v-if="!isReadonlyForm" type="primary" @click="submitForm">确 定</el-button>
          <el-button @click="cancel">{{ isReadonlyForm ? '关 闭' : '取 消' }}</el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 导入：粘贴/上传模板包 JSON；可复制 AI 提示词生成 -->
    <el-dialog
      v-model="importOpen"
      append-to-body
      destroy-on-close
      title="导入模板 JSON"
      width="720px"
      @closed="resetImportDialog"
    >
      <div class="tpl-import-hint">
        没有现成 JSON？可先
        <el-tooltip
          content="复制给 AI 的生成说明，贴到任意助手即可产出可导入的模板 JSON"
          placement="top"
        >
          <el-button link type="primary" @click="copyAiPrompt">复制提示词</el-button>
        </el-tooltip>
        让 AI 生成后再粘贴到下方
      </div>
      <el-input
        v-model="importJsonText"
        :rows="18"
        class="tpl-import-json"
        placeholder='粘贴项目模板 JSON，例如：{ "templateName": "...", "authProfiles": [...], "templateApis": [...], "templateFlows": [...], ... }'
        type="textarea"
      />
      <div class="tpl-import-actions">
        <el-upload
          :auto-upload="false"
          :show-file-list="false"
          accept=".json,application/json"
          @change="onImportFileChange"
        >
          <el-button>选择文件</el-button>
        </el-upload>
        <el-checkbox v-model="importOverwrite">同名则覆盖自定义模板</el-checkbox>
      </div>
      <div v-if="importWarnings.length" class="tpl-import-warnings">
        <div class="tpl-import-warnings__title">预览 warnings</div>
        <ul>
          <li v-for="(w, i) in importWarnings" :key="i">{{ w }}</li>
        </ul>
      </div>
      <div v-if="importSummaryText" class="tpl-import-summary">{{ importSummaryText }}</div>
      <template #footer>
        <el-button :loading="importValidating" @click="previewImport">预览校验</el-button>
        <el-button :loading="importSubmitting" type="primary" @click="confirmImport">确认导入</el-button>
        <el-button @click="importOpen = false">取 消</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="TestProjectTemplate">
/**
 * 项目模板管理页：列表、启用开关、增改查克隆、模板包导入导出。
 * 表单「端鉴权」可添加多行（路径前缀 / 托管头 / 业务响应约定）；提交时至少保留一行。
 * 另含预制接口、预制环境、预制素材、预制流、预制 AI 提示词。
 */
import { onMounted, onActivated } from 'vue'
import { useRouter } from 'vue-router'
import {
  addTestProjectTemplate,
  cloneTestProjectTemplate,
  delTestProjectTemplate,
  exportTestProjectTemplatePack,
  getTestProjectTemplate,
  getTestProjectTemplateAiPrompt,
  importTestProjectTemplatePack,
  listTestProjectTemplate,
  updateTestProjectTemplate,
  validateTestProjectTemplatePack,
} from '@/api/project/testProjectTemplate'
import PrefabricatedApiPanel from './components/PrefabricatedApiPanel.vue'
import PrefabricatedEnvPanel from './components/PrefabricatedEnvPanel.vue'
import PrefabricatedFlowPanel from './components/PrefabricatedFlowPanel.vue'
import PrefabricatedParamPanel from './components/PrefabricatedParamPanel.vue'
import PrefabricatedPromptPanel from './components/PrefabricatedPromptPanel.vue'
import { useTemplateFlowDraftStore } from './stores/templateFlowDraftStore'
import {
  emptyTemplateAuthProfileForm,
  emptyTemplateForm,
  formatPathPrefixSummary,
  formToPayload,
  parseFlows,
  templateToForm,
  validateApis,
} from './utils/templateForm'
import { copyTemplateAiPrompt, prefetchTemplateAiPrompt } from './utils/templateAiPrompt'

const { proxy } = getCurrentInstance()
const router = useRouter()
const draftStore = useTemplateFlowDraftStore()

const enableStatusOptions = [
  { label: '启用', value: 1, elTagType: 'success' },
  { label: '禁用', value: 0, elTagType: 'danger' },
]

const templateList = ref([])
const open = ref(false)
const loading = ref(true)
const showSearch = ref(true)
const ids = ref([])
const selectedRows = ref([])
const single = ref(true)
const multiple = ref(true)
const total = ref(0)
const title = ref('')
const dialogMode = ref('add')

const importOpen = ref(false)
/** 导入弹窗中的 JSON 文本 */
const importJsonText = ref('')
/** 同名自定义模板是否覆盖更新 */
const importOverwrite = ref(false)
const importWarnings = ref([])
const importSummaryText = ref('')
const importValidating = ref(false)
const importSubmitting = ref(false)

const columns = ref([
  { key: 'templateName', label: '模板名称', visible: true },
  { key: 'pathPrefix', label: '路径前缀', visible: true },
  { key: 'templateFlows', label: '预制流', visible: true },
  { key: 'templatePrompts', label: '提示词', visible: true },
  { key: 'enableStatus', label: '启用', visible: true },
  { key: 'sortNum', label: '排序', visible: true },
  { key: 'remark', label: '备注', visible: false },
  { key: 'updateTime', label: '更新时间', visible: true },
])

const columnVisible = computed(() => {
  const result = {}
  columns.value.forEach((col) => {
    result[col.key] = col.visible
  })
  return result
})

const isReadonlyForm = computed(() => dialogMode.value === 'view')

/** 端鉴权折叠面板当前展开的行下标（字符串） */
const authCollapseNames = ref(['0'])

/** 按当前端行数重置折叠展开项，使每一行都展开 */
function syncAuthCollapse() {
  const n = form.value?.authProfiles?.length || 0
  authCollapseNames.value = Array.from({ length: n }, (_, i) => String(i))
}

/** 追加一条空的端鉴权表单行并展开该行 */
function addAuthProfileRow() {
  if (!Array.isArray(form.value.authProfiles)) {
    form.value.authProfiles = [emptyTemplateAuthProfileForm()]
  }
  form.value.authProfiles.push(emptyTemplateAuthProfileForm())
  authCollapseNames.value = [...authCollapseNames.value, String(form.value.authProfiles.length - 1)]
}

/** 删除指定端行；至少保留一行 */
function removeAuthProfileRow(idx) {
  if (!Array.isArray(form.value.authProfiles) || form.value.authProfiles.length <= 1) return
  form.value.authProfiles.splice(idx, 1)
  syncAuthCollapse()
}

function enableStatusLabel(status) {
  const found = enableStatusOptions.find((item) => item.value === status)
  return found?.label || '—'
}

const data = reactive({
  form: emptyTemplateForm(),
  queryParams: {
    pageNum: 1,
    pageSize: 10,
    templateName: undefined,
    enableStatus: undefined,
  },
  rules: {
    templateName: [{ required: true, message: '模板名称不能为空', trigger: 'blur' }],
    templateApis: [{
      validator: (_rule, value, callback) => {
        try {
          validateApis(value)
          callback()
        } catch (e) {
          callback(new Error(String(e?.message || e)))
        }
      },
      trigger: 'change',
    }],
  },
})

const { queryParams, form, rules } = toRefs(data)
const apiPanelRef = ref(null)

/** 列表「预制流」列：统计 JSON 数组长度。 */
function countJsonArray(raw) {
  try {
    if (Array.isArray(raw)) return raw.length
    const list = parseFlows(raw)
    return list.length
  } catch {
    return 0
  }
}

function getList() {
  loading.value = true
  listTestProjectTemplate(queryParams.value).then((res) => {
    templateList.value = res.rows
    total.value = res.total
    loading.value = false
  })
}

function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

function resetQuery() {
  proxy.resetForm('queryRef')
  handleQuery()
}

function handleSelectionChange(selection) {
  selectedRows.value = selection
  ids.value = selection.map((item) => item.testProjectTemplateId)
  single.value = selection.length !== 1
  multiple.value = !selection.length
}

function resetFormState() {
  form.value = emptyTemplateForm()
  syncAuthCollapse()
  proxy.resetForm('templateRef')
}

function cancel() {
  open.value = false
  resetFormState()
  draftStore.clear()
}

/**
 * 打开预制流只读画布。
 * 先把当前抽屉表单写入草稿（含未点确定的其它字段），关掉抽屉再跳转，避免叠层。
 * 返回时由 restoreDraftFromCanvas 按草稿重开抽屉。
 */
function handleOpenFlowCanvas({ flowIndex }) {
  const id = form.value.testProjectTemplateId
  const templateId = id != null && id !== '' ? String(id) : 'new'
  draftStore.openCanvas({
    templateId,
    // 带回抽屉模式，返回后标题与是否可改其它字段才正确
    dialogMode: dialogMode.value,
    flowIndex,
    title: title.value,
    form: JSON.parse(JSON.stringify(form.value)),
  })
  open.value = false
  router.push(`/project/template-flow/${templateId}/${flowIndex}`)
}

/**
 * 从画布返回：用草稿恢复抽屉表单与模式。
 * 预制流图不会被画布改写；画布只可能写回 templateApis 的结构，需再点「确定」才落库。
 */
function restoreDraftFromCanvas() {
  const draft = draftStore.getDraft()
  if (!draft?.form) return
  dialogMode.value = draft.dialogMode || 'edit'
  form.value = {
    ...emptyTemplateForm(),
    ...JSON.parse(JSON.stringify(draft.form)),
  }
  if (!Array.isArray(form.value.authProfiles) || !form.value.authProfiles.length) {
    form.value.authProfiles = [emptyTemplateAuthProfileForm()]
  }
  syncAuthCollapse()
  title.value = draft.title || (dialogMode.value === 'add' ? '新增项目模板' : '修改项目模板')
  if (dialogMode.value === 'view') {
    title.value = draft.title || '查看项目模板'
  }
  open.value = true
  draftStore.clearCanvasDirtyFlag()
}

function openDialog(mode, row) {
  dialogMode.value = mode
  resetFormState()
  if (row) {
    form.value = templateToForm(row)
    syncAuthCollapse()
  }
  const titles = { add: '新增项目模板', edit: '修改项目模板', view: '查看项目模板' }
  title.value = titles[mode] || '项目模板'
  open.value = true
}

function handleAdd() {
  openDialog('add')
}

function handleView(row) {
  const id = row?.testProjectTemplateId ?? ids.value[0]
  getTestProjectTemplate(id).then((res) => {
    openDialog('view', res.data)
  })
}

function handleUpdate(row) {
  const target = row || selectedRows.value[0]
  if (!target) return
  const id = target.testProjectTemplateId
  getTestProjectTemplate(id).then((res) => {
    openDialog('edit', res.data)
  })
}

function cloneTemplateAndEdit(id) {
  if (!id) return
  cloneTestProjectTemplate(id).then((res) => {
    proxy.$modal.msgSuccess('克隆成功')
    getList()
    return getTestProjectTemplate(res.data)
  }).then((res) => {
    if (res?.data) {
      // 查看抽屉已打开时需先关再开，否则 destroy-on-close 不会重建且标题/只读态可能卡住
      open.value = false
      nextTick(() => openDialog('edit', res.data))
    }
  })
}

function handleClone(row) {
  cloneTemplateAndEdit(row?.testProjectTemplateId)
}

function handleCloneFromDialog() {
  cloneTemplateAndEdit(form.value.testProjectTemplateId)
}

function submitForm() {
  const panelResult = apiPanelRef.value?.flushAndValidate?.()
  if (panelResult && !panelResult.valid) {
    proxy.$modal.msgError(panelResult.message)
    return
  }
  proxy.$refs.templateRef.validate((valid) => {
    if (!valid) return
    let payload
    try {
      payload = formToPayload(form.value)
    } catch (e) {
      proxy.$modal.msgError(String(e?.message || e))
      return
    }
    const isEdit = dialogMode.value === 'edit' && payload.testProjectTemplateId
    const req = isEdit ? updateTestProjectTemplate(payload) : addTestProjectTemplate(payload)
    req.then(() => {
      proxy.$modal.msgSuccess(isEdit ? '修改成功' : '新增成功')
      open.value = false
      draftStore.clear()
      getList()
    })
  })
}

function handleDelete(row) {
  const idList = row?.testProjectTemplateId ? [row.testProjectTemplateId] : ids.value
  if (!idList.length) return
  proxy.$modal.confirm('是否确认删除所选项目模板？').then(() => {
    return delTestProjectTemplate(idList.join(','))
  }).then(() => {
    getList()
    proxy.$modal.msgSuccess('删除成功')
  }).catch(() => {})
}

/** 打开导入弹窗，并后台预取 AI 提示词。 */
function openImportDialog() {
  resetImportDialog()
  importOpen.value = true
  prefetchTemplateAiPrompt(getTestProjectTemplateAiPrompt)
}

/** 清空导入弹窗表单与预览状态。 */
function resetImportDialog() {
  importJsonText.value = ''
  importOverwrite.value = false
  importWarnings.value = []
  importSummaryText.value = ''
  importValidating.value = false
  importSubmitting.value = false
}

/** 复制模板包生成提示词到剪贴板。 */
function copyAiPrompt() {
  copyTemplateAiPrompt(getTestProjectTemplateAiPrompt).then((status) => {
    if (status === 'ok') {
      proxy.$modal.msgSuccess('已复制模板包生成提示词')
      return
    }
    if (status === 'empty') {
      proxy.$modal.msgError('提示词为空')
      return
    }
    proxy.$modal.msgError('获取或复制提示词失败')
  })
}

/** 解析导入框中的 JSON；空或非法则抛错。 */
function parseImportJson() {
  const text = String(importJsonText.value || '').trim()
  if (!text) {
    throw new Error('请先粘贴或上传 JSON')
  }
  try {
    return JSON.parse(text)
  } catch {
    throw new Error('JSON 格式无效')
  }
}

/** 把校验/导入结果写到 warnings 与摘要行。 */
function applyImportPreview(data) {
  const warnings = Array.isArray(data?.warnings) ? data.warnings : []
  importWarnings.value = warnings
  const summary = data?.expandedSummary || {}
  importSummaryText.value = [
    `接口 ${summary.apiCount ?? 0} 条`,
    `素材 ${summary.assetCount ?? 0} 个`,
    `环境 ${summary.envCount ?? 0} 个`,
    `测试流 ${summary.flowCount ?? 0} 条`,
  ].join(' · ')
}

/** 仅校验不写库，展示预览。 */
function previewImport() {
  let template
  try {
    template = parseImportJson()
  } catch (e) {
    proxy.$modal.msgError(String(e?.message || e))
    return
  }
  importValidating.value = true
  validateTestProjectTemplatePack(template).then((res) => {
    applyImportPreview(res.data || {})
    proxy.$modal.msgSuccess('校验通过，请查看预览后确认导入')
  }).finally(() => {
    importValidating.value = false
  })
}

/** 确认导入：按勾选决定是否覆盖同名自定义模板。 */
function confirmImport() {
  let template
  try {
    template = parseImportJson()
  } catch (e) {
    proxy.$modal.msgError(String(e?.message || e))
    return
  }
  importSubmitting.value = true
  importTestProjectTemplatePack({
    dryRun: false,
    overwriteByName: importOverwrite.value,
    template,
  }).then((res) => {
    applyImportPreview(res.data || {})
    proxy.$modal.msgSuccess('导入成功')
    importOpen.value = false
    getList()
  }).finally(() => {
    importSubmitting.value = false
  })
}

/** 选择本地 .json 文件填入导入框。 */
function onImportFileChange(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw) return
  const reader = new FileReader()
  reader.onload = () => {
    importJsonText.value = String(reader.result || '')
  }
  reader.readAsText(raw)
}

/** 导出当前行模板为 .template.json 并下载。 */
function handleExportTemplate(row) {
  const id = row?.testProjectTemplateId
  if (!id) return
  exportTestProjectTemplatePack(id).then((res) => {
    const pack = res.data || {}
    const blob = new Blob([JSON.stringify(pack, null, 2)], { type: 'application/json;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    const name = String(pack.templateName || id).replace(/[\\/:*?"<>|]/g, '_')
    a.href = url
    a.download = `${name}.template.json`
    a.click()
    URL.revokeObjectURL(url)
    proxy.$modal.msgSuccess('已导出模板包')
  })
}

/** 导出列表为 Excel（当前查询条件） */
function handleExport() {
  proxy.download(
    'project/testProjectTemplate/export',
    { ...queryParams.value },
    `testProjectTemplate_${new Date().getTime()}.xlsx`,
  )
}

getList()

function tryRestoreDraft() {
  const draft = draftStore.getDraft()
  if (!draft?.form) return
  restoreDraftFromCanvas()
}

onMounted(tryRestoreDraft)
onActivated(tryRestoreDraft)
</script>

<style lang="scss">
@use './styles/templatePrefabPanel.scss';
</style>

<style scoped lang="scss">
.tpl-import-hint {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0 2px;
  margin-bottom: 10px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
}

.tpl-import-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  margin-top: 12px;
}

/* 导入 JSON 文本框：等宽字体便于阅读完整结构 */
.tpl-import-json :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.5;
}

.tpl-import-warnings {
  margin-top: 12px;
  padding: 8px 12px;
  background: var(--el-fill-color-light);
  border-radius: 4px;
  font-size: 13px;

  &__title {
    font-weight: 600;
    margin-bottom: 4px;
  }

  ul {
    margin: 0;
    padding-left: 18px;
  }
}

.tpl-import-summary {
  margin-top: 8px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}


.tpl-readonly-alert {
  margin-bottom: 16px;
}

.tpl-readonly-multiline {
  white-space: pre-wrap;
  word-break: break-all;
}

.tpl-prefab-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.tpl-auth-collapse {
  border: none;
}

.tpl-auth-remove {
  margin-left: 8px;
}

.tpl-convention-title {
  margin: 4px 0 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.tpl-drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
