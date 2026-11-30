/**
 * HTTP 响应提取（调试台 / 前端试跑）：从 body/header/status/setCookie 取值，
 * 写入运行时 ctx 的 flow / env / asset。
 * 写入目标 name 必须是完整路径 flow|env|asset.…，按点嵌套。
 * env.baseUrl 跳过不写。
 */
import type { FlowRunContext, HttpResponseSnapshot } from './types';
import { unboxSingleton } from './compareRule';
import { simpleJsonPath } from './placeholder';
import { putDotPath } from './dotPathMaps';
import { isReservedEnvRelativePath } from './envVariableKeys';
import {
  isValidExtractTarget,
  resolveExtractTarget,
  toDisplayExtractPath,
} from './extractTargetPath';

/** 单条提取配置（对应 http 节点 data.extracts[] 元素） */
export interface ExtractTarget {
  /** 提取来源：body | header | status | setCookie | regex（regex 暂未实现执行） */
  from?: string;
  /** body 时为 $. 开头的 JsonPath；header 时为头名称；setCookie 时为 Cookie 名 */
  expr?: string;
  /** 完整写入路径：flow|env|asset.… */
  name?: string;
  /**
   * 目标为 asset.* / env.* 时：是否回写项目素材库 / 当前环境变量。
   * 缺省 true；false 时只改本次 Run 内存。
   */
  persist?: boolean;
}

/** applyExtracts 返回的已应用项（步骤报告、UI 展示用） */
export interface AppliedExtract {
  /** 规范化完整路径 */
  name: string;
  /** 作用域 flow / env / asset */
  scope: string;
  value: unknown;
}

/** 提取来源选项（属性面板下拉） */
export const EXTRACT_FROM_OPTIONS = [
  { value: 'body', label: 'Body · JsonPath' },
  { value: 'header', label: 'Header' },
  { value: 'setCookie', label: 'Set-Cookie' },
  { value: 'regex', label: 'Regex' },
  { value: 'status', label: 'Status 状态码' },
] as const;

/** 空白提取行模板：默认 body → flow.，persist 开 */
export function emptyExtractTarget(): ExtractTarget {
  return { from: 'body', expr: '', name: 'flow.', persist: true };
}

/**
 * 规范化 extracts 数组：只保留 from/expr/name/persist；
 * name 规范为展示用完整路径形。
 */
export function normalizeExtractTargetsArray(
  targets: Array<Record<string, unknown>>,
): ExtractTarget[] {
  return targets.map((t) => {
    const name = toDisplayExtractPath(t)
    const persist = t.persist === undefined ? true : Boolean(t.persist)
    return {
      from: String(t.from ?? 'body') || 'body',
      expr: String(t.expr ?? ''),
      name: name || 'flow.',
      persist,
    }
  });
}

/**
 * 判断提取行是否具备执行所需最小字段：
 * 非 status 须有 expr；name 须能解析为合法完整路径。
 */
export function isFilledExtractTarget(t: ExtractTarget | Record<string, unknown>): boolean {
  const from = String(t.from ?? 'body')
  if (from !== 'status' && !String(t.expr ?? '').trim()) return false
  return isValidExtractTarget(resolveExtractTarget(t as Record<string, unknown>))
}

/** 过滤掉未填完整的提取行 */
export function filterFilledExtracts(arr: ExtractTarget[]): ExtractTarget[] {
  return arr.filter(isFilledExtractTarget);
}

/**
 * 路径是否需要展示「回写」开关：仅 asset / env 目标需要。
 */
export function extractPathNeedsPersist(pathOrRow: string | Record<string, unknown>): boolean {
  const resolved = resolveExtractTarget(pathOrRow)
  return resolved.scope === 'asset' || resolved.scope === 'env'
}

/** 按名称取响应头，大小写不敏感 */
function resolveHeaderValue(
  headers: Record<string, unknown> | undefined,
  expr: string,
): unknown {
  if (!headers || !expr) return undefined;
  const direct = headers[expr];
  if (direct !== undefined) return direct;
  const lower = String(expr).toLowerCase();
  for (const [k, v] of Object.entries(headers)) {
    if (k.toLowerCase() === lower) return v;
  }
  return undefined;
}

/** 从 Set-Cookie 按 Cookie 名取值（忽略 Path/HttpOnly 等属性） */
function resolveSetCookieValue(
  headers: Record<string, unknown> | undefined,
  cookieName: string,
): unknown {
  if (!headers || !cookieName) return undefined;
  for (const [k, v] of Object.entries(headers)) {
    if (!k || k.toLowerCase() !== 'set-cookie') continue;
    const raws = Array.isArray(v) ? v : [v];
    for (const raw of raws) {
      if (raw == null) continue;
      const first = String(raw).split(';', 2)[0].trim();
      const eq = first.indexOf('=');
      if (eq <= 0) continue;
      const name = first.slice(0, eq).trim();
      if (name === cookieName) {
        return first.slice(eq + 1).trim();
      }
    }
  }
  return undefined;
}

/**
 * 按解析后的目标将提取值写入 ctx。
 * env 保留键 baseUrl 跳过；按作用域取对应桶再点分写入。
 */
function writeExtractValue(
  ctx: FlowRunContext,
  target: ReturnType<typeof resolveExtractTarget>,
  val: unknown,
): void {
  if (!isValidExtractTarget(target)) return
  if (target.scope === 'env' && isReservedEnvRelativePath(target.relativePath)) return

  const stored = val ?? null;
  const root =
    target.scope === 'flow' ? ctx.flow
      : target.scope === 'env' ? ctx.env
        : target.scope === 'asset' ? ctx.asset
          : null
  if (!root) return
  putDotPath(root, target.relativePath, stored)
}

/**
 * 执行提取列表：从 response 取值并写入 ctx，返回本步实际应用项
 *（name 为完整路径、scope、value）。
 */
export function applyExtracts(
  extracts: ExtractTarget[] | null | undefined,
  ctx: FlowRunContext,
  response: HttpResponseSnapshot,
): AppliedExtract[] {
  const applied: AppliedExtract[] = [];
  for (const ex of extracts ?? []) {
    const target = resolveExtractTarget(ex as Record<string, unknown>)
    if (!isValidExtractTarget(target)) continue
    if (target.scope === 'env' && isReservedEnvRelativePath(target.relativePath)) continue

    let val: unknown;
    if (ex.from === 'body') {
      val = unboxSingleton(simpleJsonPath(response.body, ex.expr ?? ''));
    } else if (ex.from === 'header') {
      val = resolveHeaderValue(response.headers, ex.expr ?? '');
    } else if (ex.from === 'setCookie') {
      val = resolveSetCookieValue(response.headers, ex.expr ?? '');
    } else if (ex.from === 'status') {
      val = response.status;
    } else {
      val = undefined;
    }

    writeExtractValue(ctx, target, val);
    applied.push({ name: target.displayPath, scope: target.scope, value: val ?? null });
  }
  return applied;
}
