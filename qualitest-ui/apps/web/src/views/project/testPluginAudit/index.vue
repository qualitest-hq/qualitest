<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryRef" :inline="true" v-show="showSearch" label-width="68px">
      <el-form-item label="操作种类" prop="kind">
        <el-input
          v-model="queryParams.kind"
          placeholder="请输入操作种类"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="测试项目ID" prop="testProjectId">
        <el-input
          v-model="queryParams.testProjectId"
          placeholder="请输入测试项目ID"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="测试项目环境ID" prop="testProjectEnvId">
        <el-input
          v-model="queryParams.testProjectEnvId"
          placeholder="请输入测试项目环境ID"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="测试流运行ID" prop="testFlowRunId">
        <el-input
          v-model="queryParams.testFlowRunId"
          placeholder="请输入测试流运行ID"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="插件标识" prop="pluginId">
        <el-input
          v-model="queryParams.pluginId"
          placeholder="请输入插件标识"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="能力名" prop="capability">
        <el-input
          v-model="queryParams.capability"
          placeholder="请输入能力名"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="能力读写效应" prop="effect">
        <el-input
          v-model="queryParams.effect"
          placeholder="请输入能力读写效应"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="是否破坏性能力" prop="destructive">
        <el-input
          v-model="queryParams.destructive"
          placeholder="请输入是否破坏性能力"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="调用来源" prop="source">
        <el-input
          v-model="queryParams.source"
          placeholder="请输入调用来源"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="执行通道" prop="channel">
        <el-input
          v-model="queryParams.channel"
          placeholder="请输入执行通道"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="是否成功" prop="ok">
        <el-input
          v-model="queryParams.ok"
          placeholder="请输入是否成功"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button
          type="primary"
          plain
          icon="Plus"
          @click="handleAdd"
          v-hasPermi="['project:testPluginAudit:add']"
        >新增</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="success"
          plain
          icon="Edit"
          :disabled="single"
          @click="handleUpdate"
          v-hasPermi="['project:testPluginAudit:edit']"
        >修改</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="danger"
          plain
          icon="Delete"
          :disabled="multiple"
          @click="handleDelete"
          v-hasPermi="['project:testPluginAudit:remove']"
        >删除</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="warning"
          plain
          icon="Download"
          @click="handleExport"
          v-hasPermi="['project:testPluginAudit:export']"
        >导出</el-button>
      </el-col>
      <right-toolbar v-model:showSearch="showSearch" @queryTable="getList" :columns="columns"></right-toolbar>
    </el-row>

    <el-table v-loading="loading" :data="testPluginAuditList" row-key="testPluginAuditId" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="55" align="center" />
      <el-table-column label="插件审计ID" align="center" key="testPluginAuditId" prop="testPluginAuditId" v-if="columnVisible['testPluginAuditId']" />
      <el-table-column label="操作种类" align="center" key="kind" prop="kind" v-if="columnVisible['kind']" />
      <el-table-column label="测试项目ID" align="center" key="testProjectId" prop="testProjectId" v-if="columnVisible['testProjectId']" />
      <el-table-column label="测试项目环境ID" align="center" key="testProjectEnvId" prop="testProjectEnvId" v-if="columnVisible['testProjectEnvId']" />
      <el-table-column label="测试流运行ID" align="center" key="testFlowRunId" prop="testFlowRunId" v-if="columnVisible['testFlowRunId']" />
      <el-table-column label="插件标识" align="center" key="pluginId" prop="pluginId" v-if="columnVisible['pluginId']" />
      <el-table-column label="能力名" align="center" key="capability" prop="capability" v-if="columnVisible['capability']" />
      <el-table-column label="能力读写效应" align="center" key="effect" prop="effect" v-if="columnVisible['effect']" />
      <el-table-column label="是否破坏性能力" align="center" key="destructive" prop="destructive" v-if="columnVisible['destructive']" />
      <el-table-column label="调用来源" align="center" key="source" prop="source" v-if="columnVisible['source']" />
      <el-table-column label="执行通道" align="center" key="channel" prop="channel" v-if="columnVisible['channel']" />
      <el-table-column label="是否成功" align="center" key="ok" prop="ok" v-if="columnVisible['ok']" />
      <el-table-column label="CLI 退出码" align="center" key="exitCode" prop="exitCode" v-if="columnVisible['exitCode']" />
      <el-table-column label="失败原因码" align="center" key="errorCode" prop="errorCode" v-if="columnVisible['errorCode']" />
      <el-table-column label="失败说明" align="center" key="errorMessage" prop="errorMessage" v-if="columnVisible['errorMessage']" />
      <el-table-column label="给人看的主句" align="center" key="headline" prop="headline" v-if="columnVisible['headline']" />
      <el-table-column label="操作者登录名" align="center" key="operName" prop="operName" v-if="columnVisible['operName']" />
      <el-table-column label="耗时" align="center" key="durationMs" prop="durationMs" v-if="columnVisible['durationMs']" />
      <el-table-column label="脱敏后的入参摘要" align="center" key="argsSummary" prop="argsSummary" v-if="columnVisible['argsSummary']" />
      <el-table-column label="脱敏后的配置/挂载/装包等详情 JSON" align="center" key="detailJson" prop="detailJson" v-if="columnVisible['detailJson']" />
      <el-table-column label="CLI 标准输出尾" align="center" key="stdoutTail" prop="stdoutTail" v-if="columnVisible['stdoutTail']" />
      <el-table-column label="CLI 标准错误尾" align="center" key="stderrTail" prop="stderrTail" v-if="columnVisible['stderrTail']" />
      <el-table-column label="系统解析后的 stdout JSON" align="center" key="stdoutJson" prop="stdoutJson" v-if="columnVisible['stdoutJson']" />
      <el-table-column label="插件贡献的摘要" align="center" key="pluginSummary" prop="pluginSummary" v-if="columnVisible['pluginSummary']" />
      <el-table-column label="插件贡献的 audit 对象 JSON" align="center" key="pluginDetailJson" prop="pluginDetailJson" v-if="columnVisible['pluginDetailJson']" />
      <el-table-column label="操作" align="center" class-name="small-padding fixed-width">
        <template #default="scope">
          <el-button link type="primary" icon="Edit" @click="handleUpdate(scope.row)" v-hasPermi="['project:testPluginAudit:edit']">修改</el-button>
          <el-button link type="primary" icon="Delete" @click="handleDelete(scope.row)" v-hasPermi="['project:testPluginAudit:remove']">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    
    <pagination
      v-show="total>0"
      :total="total"
      v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize"
      @pagination="getList"
    />

    <!-- 添加或修改平台插件审计对话框 -->
    <el-dialog :title="title" v-model="open" width="500px" append-to-body>
      <el-form ref="testPluginAuditRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="操作种类" prop="kind">
          <el-input v-model="form.kind" placeholder="请输入操作种类" />
        </el-form-item>
        <el-form-item label="测试项目ID" prop="testProjectId">
          <el-input v-model="form.testProjectId" placeholder="请输入测试项目ID" />
        </el-form-item>
        <el-form-item label="测试项目环境ID" prop="testProjectEnvId">
          <el-input v-model="form.testProjectEnvId" placeholder="请输入测试项目环境ID" />
        </el-form-item>
        <el-form-item label="测试流运行ID" prop="testFlowRunId">
          <el-input v-model="form.testFlowRunId" placeholder="请输入测试流运行ID" />
        </el-form-item>
        <el-form-item label="插件标识" prop="pluginId">
          <el-input v-model="form.pluginId" placeholder="请输入插件标识" />
        </el-form-item>
        <el-form-item label="能力名" prop="capability">
          <el-input v-model="form.capability" placeholder="请输入能力名" />
        </el-form-item>
        <el-form-item label="能力读写效应" prop="effect">
          <el-input v-model="form.effect" placeholder="请输入能力读写效应" />
        </el-form-item>
        <el-form-item label="是否破坏性能力" prop="destructive">
          <el-input v-model="form.destructive" placeholder="请输入是否破坏性能力" />
        </el-form-item>
        <el-form-item label="调用来源" prop="source">
          <el-input v-model="form.source" placeholder="请输入调用来源" />
        </el-form-item>
        <el-form-item label="执行通道" prop="channel">
          <el-input v-model="form.channel" placeholder="请输入执行通道" />
        </el-form-item>
        <el-form-item label="是否成功" prop="ok">
          <el-input v-model="form.ok" placeholder="请输入是否成功" />
        </el-form-item>
        <el-form-item label="CLI 退出码" prop="exitCode">
          <el-input v-model="form.exitCode" placeholder="请输入CLI 退出码" />
        </el-form-item>
        <el-form-item label="失败原因码" prop="errorCode">
          <el-input v-model="form.errorCode" placeholder="请输入失败原因码" />
        </el-form-item>
        <el-form-item label="失败说明" prop="errorMessage">
          <el-input v-model="form.errorMessage" type="textarea" placeholder="请输入内容" />
        </el-form-item>
        <el-form-item label="给人看的主句" prop="headline">
          <el-input v-model="form.headline" type="textarea" placeholder="请输入内容" />
        </el-form-item>
        <el-form-item label="操作者登录名" prop="operName">
          <el-input v-model="form.operName" placeholder="请输入操作者登录名" />
        </el-form-item>
        <el-form-item label="耗时" prop="durationMs">
          <el-input v-model="form.durationMs" placeholder="请输入耗时" />
        </el-form-item>
        <el-form-item label="脱敏后的入参摘要" prop="argsSummary">
          <el-input v-model="form.argsSummary" type="textarea" placeholder="请输入内容" />
        </el-form-item>
        <el-form-item label="CLI 标准输出尾" prop="stdoutTail">
          <el-input v-model="form.stdoutTail" type="textarea" placeholder="请输入内容" />
        </el-form-item>
        <el-form-item label="CLI 标准错误尾" prop="stderrTail">
          <el-input v-model="form.stderrTail" type="textarea" placeholder="请输入内容" />
        </el-form-item>
        <el-form-item label="插件贡献的摘要" prop="pluginSummary">
          <el-input v-model="form.pluginSummary" type="textarea" placeholder="请输入内容" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button type="primary" @click="submitForm">确 定</el-button>
          <el-button @click="cancel">取 消</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="TestPluginAudit">
  import { listTestPluginAudit, getTestPluginAudit, delTestPluginAudit, addTestPluginAudit, updateTestPluginAudit } from "@/api/project/testPluginAudit";

  const { proxy } = getCurrentInstance()

const testPluginAuditList = ref([])
const open = ref(false)
const loading = ref(true)
const showSearch = ref(true)
const ids = ref([])
const single = ref(true)
const multiple = ref(true)
const total = ref(0)
const title = ref("")

// 列显隐信息
const columns = ref([
  { key: 'testPluginAuditId', label: `插件审计ID`, visible: true },
  { key: 'kind', label: `操作种类`, visible: true },
  { key: 'testProjectId', label: `测试项目ID`, visible: true },
  { key: 'testProjectEnvId', label: `测试项目环境ID`, visible: true },
  { key: 'testFlowRunId', label: `测试流运行ID`, visible: true },
  { key: 'pluginId', label: `插件标识`, visible: true },
  { key: 'capability', label: `能力名`, visible: true },
  { key: 'effect', label: `能力读写效应`, visible: true },
  { key: 'destructive', label: `是否破坏性能力`, visible: true },
  { key: 'source', label: `调用来源`, visible: true },
  { key: 'channel', label: `执行通道`, visible: true },
  { key: 'ok', label: `是否成功`, visible: true },
  { key: 'exitCode', label: `CLI 退出码`, visible: true },
  { key: 'errorCode', label: `失败原因码`, visible: true },
  { key: 'errorMessage', label: `失败说明`, visible: true },
  { key: 'headline', label: `给人看的主句`, visible: true },
  { key: 'operName', label: `操作者登录名`, visible: true },
  { key: 'durationMs', label: `耗时`, visible: true },
  { key: 'argsSummary', label: `脱敏后的入参摘要`, visible: true },
  { key: 'detailJson', label: `脱敏后的配置/挂载/装包等详情 JSON`, visible: true },
  { key: 'stdoutTail', label: `CLI 标准输出尾`, visible: true },
  { key: 'stderrTail', label: `CLI 标准错误尾`, visible: true },
  { key: 'stdoutJson', label: `系统解析后的 stdout JSON`, visible: true },
  { key: 'pluginSummary', label: `插件贡献的摘要`, visible: true },
  { key: 'pluginDetailJson', label: `插件贡献的 audit 对象 JSON`, visible: true },
])

// 列显隐状态对象（以字段名为key）
const columnVisible = computed(() => {
  const result = {};
  columns.value.forEach(col => {
    result[col.key] = col.visible;
  });
  return result;
})

const data = reactive({
  form: {},
  queryParams: {
    pageNum: 1,
    pageSize: 10,
    kind: null,
    testProjectId: null,
    testProjectEnvId: null,
    testFlowRunId: null,
    pluginId: null,
    capability: null,
    effect: null,
    destructive: null,
    source: null,
    channel: null,
    ok: null,
  },
  rules: {
    kind: [
      { required: true, message: "操作种类不能为空", trigger: "blur" }
    ],
    ok: [
      { required: true, message: "是否成功不能为空", trigger: "blur" }
    ],
    headline: [
      { required: true, message: "给人看的主句不能为空", trigger: "blur" }
    ],
    createTime: [
      { required: true, message: "创建时间不能为空", trigger: "blur" }
    ]
  }
})

const { queryParams, form, rules } = toRefs(data)

/** 查询平台插件审计列表 */
function getList() {
  loading.value = true
  listTestPluginAudit(queryParams.value).then(response => {
    testPluginAuditList.value = response.rows
    total.value = response.total
    loading.value = false
  })
}

// 取消按钮
function cancel() {
  open.value = false
  reset()
}

// 表单重置
function reset() {
  form.value = {
    testPluginAuditId: null,
    kind: null,
    testProjectId: null,
    testProjectEnvId: null,
    testFlowRunId: null,
    pluginId: null,
    capability: null,
    effect: null,
    destructive: null,
    source: null,
    channel: null,
    ok: null,
    exitCode: null,
    errorCode: null,
    errorMessage: null,
    headline: null,
    operName: null,
    durationMs: null,
    argsSummary: null,
    detailJson: null,
    stdoutTail: null,
    stderrTail: null,
    stdoutJson: null,
    pluginSummary: null,
    pluginDetailJson: null,
    createTime: null
  }
  proxy.resetForm("testPluginAuditRef")
}

/** 搜索按钮操作 */
function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

/** 重置按钮操作 */
function resetQuery() {
  proxy.resetForm("queryRef")
  handleQuery()
}

// 多选框选中数据
function handleSelectionChange(selection) {
  ids.value = selection.map(item => item.testPluginAuditId)
  single.value = selection.length != 1
  multiple.value = !selection.length
}

/** 新增按钮操作 */
function handleAdd() {
  reset()
  open.value = true
  title.value = "添加平台插件审计"
}

/** 修改按钮操作 */
function handleUpdate(row) {
  reset()
  const _testPluginAuditId = row.testPluginAuditId || ids.value
  getTestPluginAudit(_testPluginAuditId).then(response => {
    form.value = response.data
    open.value = true
    title.value = "修改平台插件审计"
  })
}

/** 提交按钮 */
function submitForm() {
  proxy.$refs["testPluginAuditRef"].validate(valid => {
    if (valid) {
      if (form.value.testPluginAuditId != null) {
        updateTestPluginAudit(form.value).then(response => {
          proxy.$modal.msgSuccess("修改成功")
          open.value = false
          getList()
        })
      } else {
        addTestPluginAudit(form.value).then(response => {
          proxy.$modal.msgSuccess("新增成功")
          open.value = false
          getList()
        })
      }
    }
  })
}

/** 删除按钮操作 */
function handleDelete(row) {
  const _testPluginAuditIds = row.testPluginAuditId || ids.value
  proxy.$modal.confirm('是否确认删除平台插件审计编号为"' + _testPluginAuditIds + '"的数据项？').then(function() {
    return delTestPluginAudit(_testPluginAuditIds)
  }).then(() => {
    getList()
    proxy.$modal.msgSuccess("删除成功")
  }).catch(() => {})
}

/** 导出按钮操作 */
function handleExport() {
  proxy.download('project/testPluginAudit/export', {
    ...queryParams.value
  }, `testPluginAudit_${new Date().getTime()}.xlsx`)
}

getList()
</script>
