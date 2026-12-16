<template>
  <div class="app-container">
    <!-- 筛选：范围把调用和配置变更分开，其余按种类、插件、环境、能力、成败、时间窗 -->
    <el-form :model="queryParams" ref="queryRef" :inline="true" v-show="showSearch" label-width="80px">
      <el-form-item label="范围" prop="scope">
        <el-select v-model="queryParams.scope" placeholder="全部" clearable style="width: 140px">
          <el-option label="仅调用" value="invoke" />
          <el-option label="仅配置变更" value="config" />
        </el-select>
      </el-form-item>
      <el-form-item label="种类" prop="kind">
        <el-select v-model="queryParams.kind" placeholder="全部" clearable style="width: 140px">
          <el-option v-for="item in kindOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="插件" prop="pluginId">
        <el-input v-model="queryParams.pluginId" placeholder="插件标识" clearable @keyup.enter="handleQuery" />
      </el-form-item>
      <el-form-item label="环境ID" prop="testProjectEnvId">
        <el-input v-model="queryParams.testProjectEnvId" placeholder="环境 ID" clearable @keyup.enter="handleQuery" />
      </el-form-item>
      <el-form-item label="能力" prop="capability">
        <el-input v-model="queryParams.capability" placeholder="能力名" clearable @keyup.enter="handleQuery" />
      </el-form-item>
      <el-form-item label="结果" prop="ok">
        <el-select v-model="queryParams.ok" placeholder="全部" clearable style="width: 110px">
          <el-option label="成功" :value="1" />
          <el-option label="失败" :value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="时间">
        <el-date-picker
          v-model="dateRange"
          type="datetimerange"
          value-format="YYYY-MM-DD HH:mm:ss"
          start-placeholder="开始"
          end-placeholder="结束"
          style="width: 340px"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!-- 列表只展示人话摘要和成败；点行打开详情 -->
    <el-table v-loading="loading" :data="auditList" @row-click="openDetail">
      <el-table-column label="时间" prop="createTime" width="170" />
      <el-table-column label="操作者" prop="operName" width="110">
        <template #default="scope">{{ scope.row.operName || '—' }}</template>
      </el-table-column>
      <el-table-column label="种类" prop="kind" width="110">
        <template #default="scope">{{ kindLabel(scope.row.kind) }}</template>
      </el-table-column>
      <el-table-column label="摘要" prop="headline" min-width="320" show-overflow-tooltip />
      <el-table-column label="结果" prop="ok" width="80">
        <template #default="scope">
          <el-tag :type="scope.row.ok === 1 ? 'success' : 'danger'" size="small">
            {{ scope.row.ok === 1 ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
    </el-table>

    <pagination
      v-show="total > 0"
      :total="total"
      v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize"
      @pagination="getList"
    />

    <el-drawer v-model="detailOpen" title="审计详情" size="560px">
      <template v-if="detail">
        <p class="audit-headline">{{ detail.headline }}</p>
        <!-- 平台自己记下的壳字段：谁、何时、对哪个插件做了什么、结果如何 -->
        <el-descriptions :column="1" border size="small" class="audit-block">
          <template #title>平台记录</template>
          <el-descriptions-item label="时间">{{ detail.createTime }}</el-descriptions-item>
          <el-descriptions-item label="操作者">{{ detail.operName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="种类">{{ kindLabel(detail.kind) }}</el-descriptions-item>
          <el-descriptions-item label="结果">{{ detail.ok === 1 ? '成功' : '失败' }}</el-descriptions-item>
          <el-descriptions-item label="插件">{{ detail.pluginId || '—' }}</el-descriptions-item>
          <el-descriptions-item label="能力">{{ detail.capability || '—' }}</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.source || '—' }}</el-descriptions-item>
          <el-descriptions-item label="通道">{{ detail.channel || '—' }}</el-descriptions-item>
          <el-descriptions-item label="环境">{{ detail.testProjectEnvId || '—' }}</el-descriptions-item>
          <el-descriptions-item label="运行">
            <el-button v-if="detail.testFlowRunId" link type="primary" @click="openRun(detail)">
              {{ detail.testFlowRunId }}
            </el-button>
            <span v-else>—</span>
          </el-descriptions-item>
          <el-descriptions-item label="耗时">{{ detail.durationMs != null ? detail.durationMs + ' ms' : '—' }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorCode" label="原因码">{{ detail.errorCode }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorMessage" label="失败说明">{{ detail.errorMessage }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.argsSummary" label="入参摘要">
            <pre class="audit-pre">{{ pretty(detail.argsSummary) }}</pre>
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.detailJson" label="详情">
            <pre class="audit-pre">{{ pretty(detail.detailJson) }}</pre>
          </el-descriptions-item>
        </el-descriptions>

        <!-- 系统解析后的 CLI JSON 回包，大数组已收成条数 -->
        <el-descriptions v-if="detail.stdoutJson" :column="1" border size="small" class="audit-block">
          <template #title>CLI 回包</template>
          <el-descriptions-item v-for="row in jsonRows(detail.stdoutJson)" :key="row.key" :label="row.key">
            {{ row.value }}
          </el-descriptions-item>
        </el-descriptions>

        <!-- 插件在 stdout.audit 里自己给出的摘要和对象 -->
        <el-descriptions v-if="detail.pluginDetailJson || detail.pluginSummary" :column="1" border size="small" class="audit-block">
          <template #title>插件说明</template>
          <el-descriptions-item v-if="detail.pluginSummary" label="摘要">{{ detail.pluginSummary }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.pluginDetailJson" label="audit">
            <pre class="audit-pre">{{ pretty(detail.pluginDetailJson) }}</pre>
          </el-descriptions-item>
        </el-descriptions>

        <!-- 脱敏截断后的 CLI 原始输出，便于核对解析结果 -->
        <div v-if="detail.stdoutTail || detail.stderrTail" class="audit-block">
          <h4>原始输出</h4>
          <p v-if="detail.exitCode != null" class="audit-meta">退出码 {{ detail.exitCode }}</p>
          <pre v-if="detail.stdoutTail" class="audit-pre">{{ detail.stdoutTail }}</pre>
          <pre v-if="detail.stderrTail" class="audit-pre audit-pre--err">{{ detail.stderrTail }}</pre>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup name="TestPluginAudit">
/**
 * 插件审计页。
 * 列表展示时间、操作者、种类、人话摘要和成败；点一行打开详情。
 * 详情分四块：平台记录、CLI 回包、插件说明、原始输出。有运行 ID 时可跳到对应流运行。
 */
import { getCurrentInstance, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listTestPluginAudit, getTestPluginAudit } from '@/api/project/testPluginAudit'
import { getTestFlowRun } from '@/api/project/testFlowRun'

const { proxy } = getCurrentInstance()
const router = useRouter()

/** 种类筛选项与列表展示文案 */
const kindOptions = [
  { value: 'invoke', label: '调用' },
  { value: 'install', label: '装包' },
  { value: 'discover', label: '发现' },
  { value: 'uninstall', label: '卸包' },
  { value: 'enable', label: '启用' },
  { value: 'disable', label: '停用' },
  { value: 'mount', label: '保存挂载' },
  { value: 'push_install', label: '推送安装' },
  { value: 'push_bind', label: '推送 bind' }
]

const auditList = ref([])
const loading = ref(true)
const showSearch = ref(true)
const total = ref(0)
const dateRange = ref([])
const detailOpen = ref(false)
const detail = ref(null)

const queryParams = ref({
  pageNum: 1,
  pageSize: 10,
  scope: null,
  kind: null,
  pluginId: null,
  testProjectEnvId: null,
  capability: null,
  ok: null
})

/** 把种类码转成中文；未知种类原样显示 */
function kindLabel(kind) {
  return kindOptions.find(item => item.value === kind)?.label || kind || '—'
}

/** 按当前筛选条件拉分页列表 */
function getList() {
  loading.value = true
  const query = proxy.addDateRange({ ...queryParams.value }, dateRange.value)
  listTestPluginAudit(query).then(response => {
    auditList.value = response.rows
    total.value = response.total
    loading.value = false
  }).catch(() => {
    loading.value = false
  })
}

/** 从第一页重新搜索 */
function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

/** 清空筛选和时间窗后重新搜索 */
function resetQuery() {
  dateRange.value = []
  proxy.resetForm('queryRef')
  handleQuery()
}

/** 打开详情抽屉，单独请求该行完整底稿 */
function openDetail(row) {
  getTestPluginAudit(row.testPluginAuditId).then(response => {
    detail.value = response.data
    detailOpen.value = true
  })
}

/** 把 JSON 文本格式化成缩进展示；解析失败则原样返回 */
function pretty(text) {
  if (text == null || text === '') return ''
  if (typeof text !== 'string') return JSON.stringify(text, null, 2)
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
}

/** 把 CLI 回包 JSON 拆成键值行，方便详情里逐项展示 */
function jsonRows(text) {
  try {
    const obj = typeof text === 'string' ? JSON.parse(text) : text
    if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
      return [{ key: '回包', value: pretty(text) }]
    }
    return Object.keys(obj).map(key => ({
      key,
      value: typeof obj[key] === 'object' ? JSON.stringify(obj[key]) : String(obj[key])
    }))
  } catch {
    return [{ key: '回包', value: String(text) }]
  }
}

/** 根据审计上的运行 ID 打开对应测试流画布，并带上该次运行 */
async function openRun(row) {
  try {
    const res = await getTestFlowRun(row.testFlowRunId)
    const run = res.data?.run || res.data
    const projectId = row.testProjectId || run?.testProjectId
    if (!projectId || !run?.testFlowId) {
      proxy.$modal.msgError('找不到对应运行')
      return
    }
    router.push({
      path: `/project/flow/${projectId}/${run.testFlowId}`,
      query: { runId: String(row.testFlowRunId) }
    })
  } catch {
    proxy.$modal.msgError('打不开这次运行')
  }
}

getList()
</script>

<style scoped>
.audit-headline {
  font-size: 16px;
  font-weight: 600;
  margin: 0 0 16px;
}
.audit-block {
  margin-bottom: 16px;
}
.audit-pre {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
}
.audit-pre--err {
  color: var(--el-color-danger);
}
.audit-meta {
  margin: 0 0 8px;
  color: var(--el-text-color-secondary);
}
</style>
