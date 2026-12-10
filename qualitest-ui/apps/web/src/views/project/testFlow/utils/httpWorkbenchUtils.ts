/**
 * HTTP 节点请求工作台。
 * 打开时用接口定义，再把节点 requestValue（请求头、query、path、正文）填进参数行。
 * 保存时试填值整份写入节点 requestValue，节点上不留 requestConfig、apiPath、httpMethod。
 * 方法、路径和参数定义另写回所绑接口，写回前去掉行上的值和 JSON 示例。
 */
import { cloneRequestConfigForSave } from '@/views/project/testProject/composables/useApiDebugPersist'
import {
  emptyKVRow,
  ensureBodyShape,
  ensureTrailingEmptyRow,
  headersCookiesToRows,
  parseFlexibleJson,
} from '@/views/project/testProject/utils/apiDetailRequestWorkbench'
import { HTTP_METHODS } from '@/views/project/testProject/utils/httpMethodMeta'
import { applyRequestValueToStructure } from '@/views/project/testProject/utils/applyRequestValueToStructure'
import {
  copyRequestValue,
  fromApiRequestValue,
  fromNodeData,
  toPersistRequestValue,
  type RequestValue,
  NODE_REQUEST_VALUE_KEY,
} from '@/views/project/testProject/utils/requestValue'

export { emptyKVRow, ensureBodyShape, ensureTrailingEmptyRow, HTTP_METHODS };
export type { RequestValue };

export type KvRow = ReturnType<typeof emptyKVRow>;

/** 规范化 KV 行：补默认字段，并保证末尾有空行便于继续填写 */
export function normalizeKvRows(rows: KvRow[] | undefined): KvRow[] {
  if (!Array.isArray(rows) || !rows.length) return [emptyKVRow()];
  const out = rows.map((r) => ({ ...emptyKVRow(), ...r, _enabled: r._enabled !== false }));
  ensureTrailingEmptyRow(out);
  return out;
}

/** 统计已启用且名称或值非空的 KV 行数 */
export function countFilledRows(rows: KvRow[] | undefined) {
  return (rows || []).filter(
    (r) => r._enabled !== false && (String(r.name || '').trim() || String(r.value || '').trim()),
  ).length;
}

/**
 * 配置弹窗编辑草稿。
 * 内存中是可编辑的完整请求：接口定义加上已填进参数行的试填值。
 * 落盘时抽出请求头、query、path、正文，写入节点 data.requestValue。
 */
export interface HttpWorkbenchDraft {
  testProjectApiId: string;
  apiName: string;
  /** 所绑接口 path，只用于写回接口，不写入节点 */
  apiPath: string;
  requestConfig: {
    method: string;
    queryParams: KvRow[];
    pathParams: KvRow[];
    headerParams?: KvRow[];
    cookieParams?: KvRow[];
    body: ReturnType<typeof ensureBodyShape>;
  };
  headerRows: KvRow[];
  cookieRows: KvRow[];
}

/**
 * 从接口详情构建编辑草稿。详情里的试填值已经填在参数行上。
 * apiPath 只留在草稿里，保存时写回接口，不写入节点。
 */
export function buildWorkbenchFromApiDetail(apiDetail: Record<string, unknown> | null): HttpWorkbenchDraft {
  if (!apiDetail) {
    return {
      testProjectApiId: '',
      apiName: '',
      apiPath: '',
      requestConfig: {
        method: 'GET',
        queryParams: [emptyKVRow()],
        pathParams: [emptyKVRow()],
        headerParams: [],
        cookieParams: [],
        body: ensureBodyShape(null),
      },
      headerRows: [emptyKVRow()],
      cookieRows: [emptyKVRow()],
    };
  }
  const rc = (parseFlexibleJson(apiDetail.requestConfig) as Record<string, unknown>) || {};
  return {
    testProjectApiId: String(apiDetail.testProjectApiId ?? ''),
    apiName: String(apiDetail.apiName ?? ''),
    apiPath: String(apiDetail.apiPath ?? ''),
    requestConfig: {
      method: String(rc.method || 'GET').toUpperCase(),
      queryParams: normalizeKvRows(rc.queryParams as KvRow[]),
      pathParams: normalizeKvRows(rc.pathParams as KvRow[]),
      headerParams: Array.isArray(rc.headerParams)
        ? normalizeKvRows(rc.headerParams as KvRow[])
        : [],
      cookieParams: Array.isArray(rc.cookieParams)
        ? normalizeKvRows(rc.cookieParams as KvRow[])
        : [],
      body: ensureBodyShape(rc.body as Record<string, unknown> | null | undefined),
    },
    headerRows: headersCookiesToRows(apiDetail.headers as string),
    cookieRows: headersCookiesToRows(apiDetail.cookies as string),
  };
}

/**
 * 把节点试填值填进草稿：query、path 写入参数行，请求头同步进 headerRows。
 * 只用于打开编辑，不写回接口。
 */
export function applyRequestValueToWorkbench(
  draft: HttpWorkbenchDraft,
  requestValue: RequestValue | null | undefined,
) {
  if (!requestValue || typeof requestValue !== 'object') return;
  collectParamRowPools(draft);
  applyRequestValueToStructure(draft.requestConfig, requestValue);
  // headers 桶：既写入结构 headerParams，也合并进草稿 headerRows（发出头）
  const hdr = (requestValue as RequestValue).headers;
  if (hdr && typeof hdr === 'object') {
    const rows = [...(draft.headerRows || [])];
    for (const [name, value] of Object.entries(hdr)) {
      const key = String(name || '').trim();
      if (!key) continue;
      const existing = rows.find((r) => String(r.name || '').trim() === key);
      if (existing) {
        existing.value = value as string;
        existing._enabled = true;
      } else {
        rows.push({ ...emptyKVRow(), name: key, value: value as string, _enabled: true });
      }
    }
    draft.headerRows = normalizeKvRows(rows);
  }
  const ck = (requestValue as RequestValue).cookies;
  if (ck && typeof ck === 'object') {
    const rows = [...(draft.cookieRows || [])];
    for (const [name, value] of Object.entries(ck)) {
      const key = String(name || '').trim();
      if (!key) continue;
      const existing = rows.find((r) => String(r.name || '').trim() === key);
      if (existing) {
        existing.value = value as string;
        existing._enabled = true;
      } else {
        rows.push({ ...emptyKVRow(), name: key, value: value as string, _enabled: true });
      }
    }
    draft.cookieRows = normalizeKvRows(rows);
  }
  for (const rows of collectParamRowPools(draft)) {
    ensureTrailingEmptyRow(rows);
  }
}

/** 把 body 桶写入草稿（按当前 mode 写行或 json.example） */
export function applyBodyToDraft(draft: HttpWorkbenchDraft, body: unknown) {
  draft.requestConfig.body = ensureBodyShape(draft.requestConfig.body);
  applyRequestValueToStructure(draft.requestConfig, { body });
}

/** 临时 requestBody 字符串写入草稿 body（能 parse 则存对象） */
export function applyRequestBodyTextToDraft(draft: HttpWorkbenchDraft, requestBody: unknown) {
  if (requestBody == null || !String(requestBody).trim()) return;
  const bodyText = String(requestBody).trim();
  try {
    applyBodyToDraft(draft, JSON.parse(bodyText));
  } catch {
    applyBodyToDraft(draft, bodyText);
  }
}

/**
 * 用接口详情（结构/有效配置）叠上节点 requestValue，拼出编辑草稿。
 */
export function buildWorkbenchFromApiAndNode(
  apiDetail: Record<string, unknown> | null,
  nodeData: Record<string, unknown>,
): HttpWorkbenchDraft {
  const draft = buildWorkbenchFromApiDetail(apiDetail);
  if (!nodeData?.testProjectApiId && !draft.testProjectApiId) {
    return draft;
  }
  if (nodeData.testProjectApiId) {
    draft.testProjectApiId = String(nodeData.testProjectApiId);
  }
  const rc = (parseFlexibleJson(apiDetail?.requestConfig) as Record<string, unknown>) || draft.requestConfig;
  const rv = fromNodeData(nodeData, apiDetail?.requestValue, rc as Record<string, unknown>);
  applyRequestValueToWorkbench(draft, rv);
  return draft;
}

/**
 * 换绑接口时一次性把接口测值与脚本写入节点 data（深拷贝）；已绑定后不再自动同步。
 */
export function copyApiBindingToNodeData(
  nodeData: Record<string, unknown>,
  apiDetail: Record<string, unknown>,
) {
  const rc = (parseFlexibleJson(apiDetail.requestConfig) as Record<string, unknown>) || {};
  const rv = copyRequestValue(fromApiRequestValue(apiDetail.requestValue, rc));
  const persisted = toPersistRequestValue(rv);
  if (persisted) {
    nodeData[NODE_REQUEST_VALUE_KEY] = persisted;
  } else {
    delete nodeData[NODE_REQUEST_VALUE_KEY];
  }
  const pre = apiDetail.preRequestScript;
  const post = apiDetail.postRequestScript;
  if (pre != null && String(pre).trim()) {
    nodeData.preRequestScript = String(pre);
  } else {
    delete nodeData.preRequestScript;
  }
  if (post != null && String(post).trim()) {
    nodeData.postRequestScript = String(post);
  } else {
    delete nodeData.postRequestScript;
  }
  delete nodeData.headers;
  delete nodeData.cookies;
  delete nodeData.apiAuthMode;
  delete nodeData.authProfileId;
}

/** 从草稿 KV 行收集已填参数名→值 */
function collectFilledParamDefaults(rows: KvRow[]): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const r of rows || []) {
    if (r._enabled === false) continue;
    const name = String(r.name || '').trim();
    if (!name) continue;
    if (r.value == null || String(r.value).trim() === '') continue;
    out[name] = r.value;
  }
  return out;
}

/** 从草稿取出 mode=json 时的 body.json.example；空则 undefined */
function extractBodyExampleFromDraft(draft: HttpWorkbenchDraft): unknown | undefined {
  const body = draft.requestConfig.body as Record<string, unknown> | undefined;
  if (!body || body.mode !== 'json') return undefined;
  const example = (body.json as Record<string, unknown> | undefined)?.example;
  if (example == null || String(example).trim() === '') return undefined;
  if (typeof example === 'string') {
    try {
      return JSON.parse(example);
    } catch {
      return example;
    }
  }
  return example;
}

/**
 * 草稿里可叠测值的参数行池：query、path、formData、urlencoded。
 * 会顺带 ensureBodyShape，保证 body 子数组存在。
 */
function collectParamRowPools(draft: HttpWorkbenchDraft): KvRow[][] {
  const body = ensureBodyShape(draft.requestConfig.body) as Record<string, unknown> & {
    formData?: KvRow[];
    urlencoded?: KvRow[];
  };
  draft.requestConfig.body = body as HttpWorkbenchDraft['requestConfig']['body'];
  const pools: KvRow[][] = [
    draft.requestConfig.queryParams,
    draft.requestConfig.pathParams,
  ];
  if (Array.isArray(body.formData)) pools.push(body.formData);
  if (Array.isArray(body.urlencoded)) pools.push(body.urlencoded);
  return pools;
}

/**
 * 从草稿抽出节点试填值，按请求头、query、path、正文存放。
 * query、path 来自参数行；请求头合并声明头与 headerRows；
 * 正文按 body.mode 取 urlencoded、formData 字段或 json.example。
 */
export function buildRequestValueFromDraft(draft: HttpWorkbenchDraft): RequestValue {
  const query = collectFilledParamDefaults(draft.requestConfig.queryParams);
  const path = collectFilledParamDefaults(draft.requestConfig.pathParams);
  const body = ensureBodyShape(draft.requestConfig.body) as Record<string, unknown>;
  const mode = String(body.mode || '').toLowerCase();
  const rv: RequestValue = {};
  if (Object.keys(query).length) rv.query = query;
  if (Object.keys(path).length) rv.path = path;

  const headerFromDeclared = collectFilledParamDefaults(
    ((draft.requestConfig as Record<string, unknown>).headerParams as KvRow[]) || [],
  );
  const headerFromRows = collectFilledParamDefaults(draft.headerRows);
  const headers = { ...headerFromDeclared, ...headerFromRows };
  if (Object.keys(headers).length) rv.headers = headers;

  const cookies = collectFilledParamDefaults(draft.cookieRows);
  if (Object.keys(cookies).length) rv.cookies = cookies;

  if (mode === 'urlencoded' || mode === 'x-www-form-urlencoded') {
    const fields = collectFilledParamDefaults((body.urlencoded as KvRow[]) || []);
    if (Object.keys(fields).length) rv.body = fields;
  } else if (mode === 'form-data' || mode === 'multipart/form-data') {
    const fields = collectFilledParamDefaults((body.formData as KvRow[]) || []);
    if (Object.keys(fields).length) rv.body = fields;
  } else {
    const example = extractBodyExampleFromDraft(draft);
    if (example !== undefined) rv.body = example;
  }
  return rv;
}

/** 把 KV 行里出现的参数名补进声明行（仅补名，不写值）。 */
function upsertDeclaredParamNames(declared: KvRow[] | undefined, rows: KvRow[]): KvRow[] {
  const out = normalizeKvRows(declared?.length ? [...declared] : []);
  const names = new Set(
    out.map((r) => String(r.name || '').trim()).filter((n) => n.length > 0),
  );
  for (const r of rows || []) {
    if (r._enabled === false) continue;
    const name = String(r.name || '').trim();
    if (!name || names.has(name)) continue;
    names.add(name);
    const insertAt = Math.max(0, out.length - 1);
    out.splice(insertAt, 0, { ...emptyKVRow(), name, _enabled: true });
  }
  ensureTrailingEmptyRow(out);
  return out;
}

/**
 * 保存前补齐 requestConfig 里的声明参数行：headers/cookies 表上的新参数名写回 headerParams/cookieParams。
 */
export function prepareRequestConfigForAssetPersist(draft: HttpWorkbenchDraft) {
  const rc = {
    ...draft.requestConfig,
    headerParams: upsertDeclaredParamNames(
      (draft.requestConfig as { headerParams?: KvRow[] }).headerParams,
      draft.headerRows,
    ),
    cookieParams: upsertDeclaredParamNames(
      (draft.requestConfig as { cookieParams?: KvRow[] }).cookieParams,
      draft.cookieRows,
    ),
  };
  return rc as HttpWorkbenchDraft['requestConfig'];
}

/**
 * 抽出写回接口的请求定义：去掉参数行 value 和 json.example。
 * 这样服务端拆试填值时不会把节点上的测填值写进接口。接口已有试填值保持不动。
 */
export function structureRequestConfigForAsset(requestConfig: HttpWorkbenchDraft['requestConfig']) {
  const stripped = cloneRequestConfigForSave(requestConfig) as Record<string, unknown>;
  const dropValue = (rows: unknown) => {
    if (!Array.isArray(rows)) return;
    for (const row of rows) {
      if (row && typeof row === 'object') delete (row as Record<string, unknown>).value;
    }
  };
  dropValue(stripped.queryParams);
  dropValue(stripped.pathParams);
  dropValue(stripped.headerParams);
  dropValue(stripped.cookieParams);
  const body = stripped.body as Record<string, unknown> | undefined;
  if (body) {
    dropValue(body.formData);
    dropValue(body.urlencoded);
    const json = body.json as Record<string, unknown> | undefined;
    if (json) delete json.example;
  }
  return stripped;
}

/**
 * 把编辑草稿写回节点 data：试填值写入 requestValue（请求头、query、path、正文），删除 requestConfig 和 requestBody。
 * 项目节点不存 apiPath、httpMethod，方法与路径只在所绑接口上。
 * 鉴权 mode 与 Profile 有值则落盘，无值则删键。
 */
export function applyWorkbenchToNodeData(
  data: Record<string, unknown>,
  draft: HttpWorkbenchDraft,
  _assetBaseline?: HttpWorkbenchDraft | null,
) {
  data.testProjectApiId = draft.testProjectApiId;
  delete data.apiName;
  delete data.apiPath;
  delete data.httpMethod;
  delete data.apiAuthMode;
  delete data.authProfileId;
  delete data.headers;
  delete data.cookies;

  const rv = toPersistRequestValue(buildRequestValueFromDraft(draft));
  if (rv) {
    data[NODE_REQUEST_VALUE_KEY] = rv;
  } else {
    delete data[NODE_REQUEST_VALUE_KEY];
  }
  delete data.requestConfig;
  delete data.requestBody;
}

/**
 * HTTP 配置弹窗保存的统一出口。
 * 克隆节点 data，把工作台草稿写成整份 requestValue。
 */
export function commitHttpWorkbenchData(
  nodeData: Record<string, unknown>,
  draft: HttpWorkbenchDraft,
  assetBaseline?: HttpWorkbenchDraft | null,
): Record<string, unknown> {
  const data = { ...nodeData };
  applyWorkbenchToNodeData(data, draft, assetBaseline);
  return data;
}

/**
 * 按节点试填值里的请求头、query、path、正文，加上节点 headers、cookies 行，统计数量，供属性面板摘要。
 */
export function countHttpParamStats(data: Record<string, unknown>) {
  const rv = fromNodeData(data);
  const queryCount = Object.keys(rv.query || {}).length;
  const pathCount = Object.keys(rv.path || {}).length;
  const headerBucket = Object.keys(rv.headers || {}).length;
  const bodyCount =
    rv.body != null && String(rv.body).trim() !== ''
      ? typeof rv.body === 'object' && !Array.isArray(rv.body)
        ? Math.max(1, Object.keys(rv.body as object).length)
        : 1
      : 0;

  return {
    query: queryCount,
    path: pathCount,
    headers: headerBucket,
    cookies: Object.keys(rv.cookies || {}).length,
    body: bodyCount,
  };
}

/** DebugKvSheet 各标签页的列标题与占位符 */
export const KV_SHEET_LABELS: Record<string, { name: string; value: string; namePh: string; valuePh: string }> = {
  headers: { name: 'Header 名', value: '值', namePh: 'Header 名', valuePh: '值' },
  query: { name: '参数名', value: '参数值', namePh: '名称', valuePh: '值' },
  path: { name: 'Path 变量', value: '参数值', namePh: '变量名', valuePh: '值' },
  cookies: { name: '名称', value: '值', namePh: 'Cookie 名', valuePh: '值' },
  urlencoded: { name: '字段名', value: '字段值', namePh: '名称', valuePh: '值' },
};
