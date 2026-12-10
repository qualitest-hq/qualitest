/**
 * 节点 data 工具：生成 id、创建默认 data、格式化画布副标题（运行时计算，不写入 data）。
 */
import { formatAssignSummary, formatAssignAssignment, getAssignAssignments } from '@/utils/flow/assign';
import { condOpLabel, normalizeOperator, unboxSingleton } from '@/utils/flow/compareRule';
import { filterFilledExtracts } from '@/utils/flow/extract';
import { toDisplayExtractPath } from '@/utils/flow/extractTargetPath';
import { formatInputSummary } from '@/utils/flow/inputFields';

export { formatAssignAssignment, getAssignAssignments } from '@/utils/flow/assign';

import { getActivePinia } from 'pinia';

import { findTemplateApiDetail } from '@/views/project/testProjectTemplate/utils/synthesizeTemplateApiTree';

import { ASSERT_LEFT_LABELS, NODE_TYPES } from '../constants/nodeTypes';
import { useFlowCanvasStore } from '../stores/flowCanvasStore';
import { formatConditionSummary, normalizeConditionBranches } from './conditionUtils';
import { formatExternalSummary, isHttpExternalNodeType } from './httpSummary';
import { nextSnowflakeId } from '@/utils/flow/snowflakeId';

/** 实测展示最大长度（超出截断） */
const LEFT_ACTUAL_MAX_LEN = 80;

/** exists 对象预览优先展示的字段 */
const PREFERRED_PREVIEW_KEYS = ['couponId', 'couponName', 'id', 'name'] as const;

/** 生成画布节点 id（雪花数字串） */
export function generateNodeId(_type?: string): string {
  return nextSnowflakeId();
}

export function getAssertRules(data: Record<string, unknown> | undefined) {
  if (!data) return [];
  return (data.rules as Array<Record<string, unknown>>) ?? [];
}

export function formatAssertLeftLabel(left: string) {
  const key = String(left || '').trim();
  return ASSERT_LEFT_LABELS[key] || key;
}

export function formatAssertRule(rule: Record<string, unknown>) {
  if (!rule || !String(rule.left || '').trim()) return '未配置断言';
  const left = formatAssertLeftLabel(String(rule.left));
  if (rule.operator === 'exists') return `${left} 存在`;
  const right = rule.right != null && String(rule.right) !== '' ? ` ${rule.right}` : '';
  return `${left} ${condOpLabel(String(rule.operator))}${right}`;
}

/** 截断过长实测文案 */
function truncateActual(text: string): string {
  if (text.length <= LEFT_ACTUAL_MAX_LEN) return text;
  return `${text.slice(0, LEFT_ACTUAL_MAX_LEN - 1)}…`;
}

/** 展示用字符串；循环引用等无法序列化时退回 String */
function stringifyValue(value: unknown): string {
  try {
    return JSON.stringify(value);
  } catch {
    return String(value);
  }
}

/** 从对象挑最多 2 个短字段做预览 */
function formatObjectPreview(obj: Record<string, unknown>): string {
  const keys: string[] = [];
  for (const k of PREFERRED_PREVIEW_KEYS) {
    if (Object.prototype.hasOwnProperty.call(obj, k) && keys.length < 2) keys.push(k);
  }
  if (keys.length < 2) {
    for (const k of Object.keys(obj)) {
      if (!keys.includes(k) && keys.length < 2) keys.push(k);
    }
  }
  if (!keys.length) return '';
  return keys.map((k) => `${k}=${stringifyValue(obj[k])}`).join(' ');
}

function isPlainObject(v: unknown): v is Record<string, unknown> {
  return v != null && typeof v === 'object' && !Array.isArray(v);
}

/**
 * Run / 报告用的左值实测短文案。
 * exists：数组 →「命中 n 条」(+ 单条对象短字段)；空 →「无」。其它运算符先解包单元素再 stringify。
 */
export function formatLeftActualForDisplay(operator: string | undefined, leftActual: unknown): string {
  if (normalizeOperator(operator) === 'exists') {
    if (leftActual == null) return '无';
    if (Array.isArray(leftActual)) {
      if (leftActual.length === 0) return '无';
      let text = `命中 ${leftActual.length} 条`;
      if (leftActual.length === 1 && isPlainObject(leftActual[0])) {
        const preview = formatObjectPreview(leftActual[0]);
        if (preview) text = `${text} · ${preview}`;
      } else if (leftActual.length === 1) {
        text = `${text} · ${stringifyValue(leftActual[0])}`;
      }
      return truncateActual(text);
    }
    if (isPlainObject(leftActual)) {
      const preview = formatObjectPreview(leftActual);
      return truncateActual(preview ? `存在 · ${preview}` : '存在');
    }
    if (typeof leftActual === 'string' && leftActual === '') return '无';
    return truncateActual(stringifyValue(leftActual));
  }

  return truncateActual(stringifyValue(unboxSingleton(leftActual)));
}

/** Run 详情展示：规则文案后追加左值实测（leftActual） */
export function formatAssertRuleWithActual(rule: Record<string, unknown>) {
  const base = formatAssertRule(rule);
  if (!('leftActual' in rule)) return base;
  const actual = formatLeftActualForDisplay(
    rule.operator != null ? String(rule.operator) : undefined,
    rule.leftActual,
  );
  return `${base}（实际: ${actual}）`;
}

export function formatAssertSummary(data: Record<string, unknown>) {
  const rules = getAssertRules(data).filter((r) => String(r.left || '').trim());
  if (!rules.length) return '点击配置断言';
  return rules.map(formatAssertRule).join(' 且 ');
}

/** 脚本节点卡片副标题：语言 + 源码长度或「未配置源码」 */
export function formatScriptSummary(data: Record<string, unknown>) {
  const lang = String(data.language || 'javascript');
  const langLabel = lang === 'python' ? 'Python' : 'JavaScript';
  const source = String(data.source || '');
  if (!source.trim()) return `${langLabel} · 未配置源码`;
  return `${langLabel} · ${source.length} 字符`;
}

function countFilledRows(rows: Array<Record<string, unknown>> | undefined) {
  return (rows || []).filter(
    (r) => r._enabled !== false && (String(r.name || '').trim() || String(r.value || '').trim()),
  ).length;
}

/**
 * 从当前画布的接口目录取所绑接口的方法和路径。
 * 项目节点上不存这两项。没有活动的状态仓库时显示为破折号。
 */
function boundApiSummary(apiId: unknown) {
  if (!getActivePinia()) return null;
  const store = useFlowCanvasStore();
  const id = String(apiId ?? '').trim();
  if (!id) return null;
  if (store.canvasMode === 'template') {
    const detail = findTemplateApiDetail(store.templateApiCatalog, id) as Record<string, unknown> | null;
    if (!detail) return null;
    return {
      httpMethod: String(detail.httpMethod || ''),
      apiPath: String(detail.apiPath || ''),
      apiName: String(detail.apiName || ''),
    };
  }
  const row = store.projectApiCatalog.find((item) => item.testProjectApiId === id);
  if (!row) return null;
  return { httpMethod: row.httpMethod, apiPath: row.apiPath, apiName: row.apiName };
}

/** HTTP 节点卡片副标题。项目节点读接口目录；http-external 读 url / method。 */
export function formatHttpRequestLine(
  data: Record<string, unknown>,
  nodeType?: string | null,
) {
  if (
    isHttpExternalNodeType(nodeType) ||
    (nodeType == null && String(data.url ?? '').trim() !== '' && !data.testProjectApiId)
  ) {
    const method = String(data.method || 'GET').toUpperCase();
    const url = String(data.url || '—');
    let line = formatExternalSummary(method, url);
    const timeoutMs = data.timeoutMs;
    if (timeoutMs != null && timeoutMs !== '') line += ` · ${timeoutMs}ms`;
    return line;
  }
  if (!data?.testProjectApiId) return '请选择项目接口';
  const api = boundApiSummary(data.testProjectApiId);
  const method = api?.httpMethod || '—';
  const path = (api?.apiPath && api.apiPath.trim()) || api?.apiName || '—';
  let line = `${String(method).toUpperCase()} ${path}`;
  // 参数个数：节点试填值里的请求头、query、path，加上节点 headers、cookies 行
  const rv = (data.requestValue as Record<string, unknown>) || {};
  const query = (rv.query as Record<string, unknown>) || {};
  const pathBucket = (rv.path as Record<string, unknown>) || {};
  const hdrBucket = (rv.headers as Record<string, unknown>) || {};
  let paramCount =
    Object.keys(query).length +
    Object.keys(pathBucket).length +
    Object.keys(hdrBucket).length +
    countFilledRows(data.headers as Array<Record<string, unknown>>) +
    countFilledRows(data.cookies as Array<Record<string, unknown>>) +
    (rv.body != null && String(rv.body).trim() !== '' ? 1 : 0);
  if (paramCount) line += ` · ${paramCount} 项参数`;
  const timeoutMs = data.timeoutMs;
  if (timeoutMs != null && timeoutMs !== '') line += ` · ${timeoutMs}ms`;
  return line;
}

/** 子流节点卡片副标题 */
export function formatSubflowSummary(data: Record<string, unknown>) {
  let name = String(data.subflowName || '').trim();
  if (!name && data.subflowId != null && String(data.subflowId).trim()) {
    name = `子流#${data.subflowId}`;
  }
  if (!name && data.templateId) {
    name = String(data.templateId);
  }
  if (!name) return '请选择子流';
  return name;
}

/** 返回节点卡片副标题：from 路径；http-return 追加目标状态码 */
function formatReturnSummary(type: string, data: Record<string, unknown>): string {
  const from = String(data.from ?? 'flow.out').trim() || 'flow.out';
  if (type === 'http-return') {
    const statusRaw = data.status;
    const status =
      statusRaw != null && String(statusRaw).trim() !== '' ? String(statusRaw).trim() : '200';
    return `${from} → HTTP ${status}`;
  }
  return from;
}

/** 按节点类型生成卡片副标题（只读，不落盘） */
export function formatNodeSummary(type: string, data: Record<string, unknown>): string {
  switch (type) {
    case 'http':
    case 'http-external': {
      let line = formatHttpRequestLine(data, type);
      const extractCount = filterFilledExtracts((data.extracts as never[]) || []).length;
      if (extractCount) line += ` · 提取 ${extractCount} 项`;
      return line;
    }
    case 'assert':
      return formatAssertSummary(data);
    case 'delay':
      return `${data.ms || 0} ms`;
    case 'condition':
      return formatConditionSummary(data);
    case 'assign':
      return formatAssignSummary(data);
    case 'script':
      return formatScriptSummary(data);
    case 'subflow':
      return formatSubflowSummary(data);
    case 'input':
      return formatInputSummary(data);
    case 'http-return':
    case 'subflow-return':
      return formatReturnSummary(type, data);
    case 'http-entry': {
      const method = String(data.method || 'POST');
      const path = String(data.path || '');
      return `${method} ${path}`.trim();
    }
    case 'scenario-entry': {
      const n = Array.isArray(data.scenarios) ? data.scenarios.length : 0;
      return n ? `${n} 个场景` : '未配置场景';
    }
    case 'subflow-entry':
      return '子流入口';
    default:
      return '';
  }
}

/** 合并 NODE_TYPES 默认值与覆盖项，condition 自动补 branches */
export function createNodeData(type: string, override: Record<string, unknown> = {}) {
  const cfg = NODE_TYPES[type];
  if (!cfg) throw new Error(`Unknown node type: ${type}`);
  const merged = { ...cfg.defaults, ...override };
  const data = { ...merged };
  // condition：normalize* 写回默认 IF+ELSE（含空数组）；渲染路径用 getConditionBranches 只读
  if (type === 'condition') {
    normalizeConditionBranches(data);
  }
  // 场景入口无场景行时补一条默认冒烟项，便于保存与批量跑
  if (type === 'scenario-entry') {
    const scenarios = data.scenarios;
    if (!Array.isArray(scenarios) || scenarios.length === 0) {
      data.scenarios = [
        {
          id: nextSnowflakeId(),
          name: '默认（冒烟）',
          envId: '',
          inSeed: {},
          remark: '',
        },
      ];
    }
  }
  return data;
}

export function getExtractChipTitle(t: Record<string, unknown>) {
  const from = t.from || 'body';
  const expr = t.expr || '';
  return `${from}: ${expr}`;
}

export function formatExtractTargetDest(t: Record<string, unknown>) {
  const display = toDisplayExtractPath(t)
  if (display && !display.endsWith('.')) return display
  return String(t.scope || 'flow') + '.?'
}

