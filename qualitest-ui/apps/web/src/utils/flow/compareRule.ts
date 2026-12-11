/**
 * 断言节点、条件分支的单条比较规则求值。
 * 左值按路径从运行时上下文读取；右值先做宽松占位符替换再比较。
 */
import type { FlowRunContext } from './types';
import { resolvePathSegment } from './placeholder';
import { resolvePlaceholderString } from './placeholder';

/** 单条比较规则：左值路径、运算符、右值（可含占位符） */
export interface CompareRule {
  left?: string;
  operator?: string;
  right?: string;
}

/** 条件/断言下拉可选的比较运算符 */
export const COND_OPERATORS = [
  { value: 'eq', label: '等于' },
  { value: 'ne', label: '不等于' },
  { value: 'gt', label: '大于' },
  { value: 'lt', label: '小于' },
  { value: 'gte', label: '大于等于' },
  { value: 'lte', label: '小于等于' },
  { value: 'contains', label: '包含' },
  { value: 'not_contains', label: '不包含' },
  { value: 'exists', label: '存在' },
] as const;

export type CondOperator = (typeof COND_OPERATORS)[number]['value'];

/** 运算符 value → 中文标签 */
export function condOpLabel(op: string | undefined): string {
  return COND_OPERATORS.find((o) => o.value === op)?.label ?? op ?? '';
}

/**
 * 运算符别名归一：equals/== → eq；不等别名 → ne；
 * notempty → exists；&lt;/&gt;/&lt;=/&gt;= 与英文别名 → lt/gt/lte/gte；空 → eq。
 */
export function normalizeOperator(raw: string | undefined | null): string {
  if (raw == null || String(raw).trim() === '') return 'eq';
  const lower = String(raw).trim().toLowerCase();
  switch (lower) {
    case 'equals':
    case 'equal':
    case '==':
      return 'eq';
    case 'notequals':
    case 'not_equals':
    case 'neq':
    case '!=':
      return 'ne';
    case 'notempty':
    case 'not_empty':
    case 'isnotempty':
    case 'is_not_empty':
      return 'exists';
    case 'lessthan':
    case 'less_than':
    case '<':
      return 'lt';
    case 'lessthanorequal':
    case 'less_than_or_equal':
    case 'ltequal':
    case '<=':
      return 'lte';
    case 'greaterthan':
    case 'greater_than':
    case '>':
      return 'gt';
    case 'greaterthanorequal':
    case 'greater_than_or_equal':
    case 'gtequal':
    case '>=':
      return 'gte';
    default:
      return lower;
  }
}

/**
 * 规范为可比较值：number 保留；纯数字字符串解析为 number；数组保持；其余为字符串。
 */
export function coerceComparable(val: unknown): unknown {
  if (val == null) return val;
  if (typeof val === 'number') return val;
  if (Array.isArray(val)) return val;
  const s = String(val).trim();
  if (s === '') return '';
  if (!/^-?\d+(\.\d+)?([eE][+-]?\d+)?$/.test(s)) return s;
  const n = Number(s);
  if (Number.isNaN(n)) return s;
  if (Number.isInteger(n) || n === Math.floor(n)) return Math.trunc(n);
  return n;
}

/** 是否像可解析的作用域路径（裸写右值场景，与后端一致）。 */
function looksLikeScopePath(path: string): boolean {
  const p = path.trim();
  return (
    p.startsWith('flow.') ||
    p.startsWith('env.') ||
    p.startsWith('asset.') ||
    p.startsWith('http.') ||
    p.startsWith('$')
  );
}

/**
 * 右值解析：支持 {{flow.x}}，也支持裸写 flow.x / env.x / asset.x / http… / $…。
 */
function resolveRightValue(rightRaw: unknown, ctx: FlowRunContext): unknown {
  if (rightRaw == null) return '';
  const trimmed = String(rightRaw).trim();
  if (trimmed === '') return '';
  let asPath = trimmed;
  if (asPath.startsWith('{{') && asPath.endsWith('}}') && asPath.length >= 4) {
    asPath = asPath.slice(2, -2).trim();
  }
  if (looksLikeScopePath(asPath)) {
    const pathValue = resolvePathSegment(ctx, asPath);
    if (pathValue != null) return pathValue;
  }
  return resolvePlaceholderString(trimmed, ctx, 'lenient');
}

/** 相等比较：数字按数值比（避免 195.0 与 195 字符串不相等）。 */
function compareEquals(left: unknown, right: unknown): boolean {
  if (left == null && right == null) return true;
  if (left == null || right == null) return false;
  if (left === right) return true;
  if (typeof left === 'number' || typeof right === 'number') {
    const l = asNumber(left);
    const r = asNumber(right);
    // 一侧不是数值时不相等，不能把缺失/空串/非数字当 0
    return l != null && r != null && l === r;
  }
  return String(left) === String(right);
}

/** 转数值；null、空串、非数字返回 null（与后端 asNumber 同语义） */
function asNumber(val: unknown): number | null {
  if (val == null) return null;
  if (typeof val === 'number') return Number.isFinite(val) ? val : null;
  const text = String(val).trim();
  if (text === '') return null;
  const n = Number(text);
  return Number.isFinite(n) ? n : null;
}

/** gt/lt/gte/lte：两侧都是数值才比较，否则不通过 */
function compareOrder(left: unknown, right: unknown, op: string): boolean {
  const l = asNumber(left);
  const r = asNumber(right);
  if (l == null || r == null) return false;
  switch (op) {
    case 'gt':
      return l > r;
    case 'lt':
      return l < r;
    case 'gte':
      return l >= r;
    case 'lte':
      return l <= r;
    default:
      return false;
  }
}

/** 求值明细：是否通过 + 左值实测 */
export interface CompareEvalDetail {
  passed: boolean;
  leftActual: unknown;
}

/**
 * exists：非 null；非空串；数组/对象非空则通过；其它标量视为存在。
 */
function existsValue(leftRaw: unknown): boolean {
  if (leftRaw == null) return false;
  if (typeof leftRaw === 'string') return leftRaw !== '';
  if (Array.isArray(leftRaw)) return leftRaw.length > 0;
  if (typeof leftRaw === 'object') return Object.keys(leftRaw as object).length > 0;
  return true;
}

/** 数组长度 > 1 */
function isMultiValue(leftRaw: unknown): boolean {
  return Array.isArray(leftRaw) && leftRaw.length > 1;
}

/** 数组恰好 1 个元素时取出该元素（断言 / extract 共用） */
export function unboxSingleton(leftRaw: unknown): unknown {
  if (Array.isArray(leftRaw) && leftRaw.length === 1) return leftRaw[0];
  return leftRaw;
}

/** 需要标量左值的比较运算符 */
function isScalarCompareOp(op: string): boolean {
  return op === 'eq' || op === 'ne' || op === 'gt' || op === 'lt' || op === 'gte' || op === 'lte';
}

/**
 * contains：左值为数组时任一元素转字符串包含右值即通过；否则按标量字符串包含判断。
 */
function containsValue(leftRaw: unknown, leftCoerced: unknown, right: unknown): boolean {
  const rightStr = String(right);
  if (Array.isArray(leftRaw)) {
    return leftRaw.some((item) => String(item).includes(rightStr));
  }
  return String(leftCoerced).includes(rightStr);
}

/**
 * 求值并返回是否通过与左值实测。
 * 多元素数组做 eq/ne/数值比较时直接失败（仅长度 1 可拆箱）。
 */
export function evalCompareRuleDetailed(rule: CompareRule, ctx: FlowRunContext): CompareEvalDetail {
  const leftRaw = resolvePathSegment(ctx, String(rule.left ?? '').trim());
  const op = normalizeOperator(rule.operator);

  if (op === 'exists') {
    return { passed: existsValue(leftRaw), leftActual: leftRaw };
  }

  if (isMultiValue(leftRaw) && isScalarCompareOp(op)) {
    return { passed: false, leftActual: leftRaw };
  }

  const leftUnboxed = unboxSingleton(leftRaw);
  const left = coerceComparable(leftUnboxed);
  const right = coerceComparable(resolveRightValue(rule.right, ctx));

  let passed = false;
  switch (op) {
    case 'eq':
      passed = compareEquals(left, right);
      break;
    case 'ne':
      passed = !compareEquals(left, right);
      break;
    case 'gt':
    case 'lt':
    case 'gte':
    case 'lte':
      passed = compareOrder(left, right, op);
      break;
    case 'contains':
      passed = containsValue(leftRaw, left, right);
      break;
    case 'not_contains':
      passed = !containsValue(leftRaw, left, right);
      break;
    default:
      passed = false;
  }
  return { passed, leftActual: leftRaw };
}

/**
 * 求值是否通过。
 * 左值按路径取值；右值先宽松替换占位符；多条 rules 的 AND 由调用方负责。
 */
export function evalCompareRule(rule: CompareRule, ctx: FlowRunContext): boolean {
  return evalCompareRuleDetailed(rule, ctx).passed;
}

/** 编辑器新增行的空规则模板 */
export function emptyCompareRule(): CompareRule {
  return { left: '', operator: 'eq', right: '' };
}

/** assert 节点默认规则：业务 code 等于 0 */
export function defaultAssertRules(): CompareRule[] {
  return [{ left: 'http.body.data.code', operator: 'eq', right: '0' }];
}
