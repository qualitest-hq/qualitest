/**
 * 外联 HTTP 节点 requestValue 与键值表互转（map 桶，无 _enabled 行语义）。
 */

export type ExternalKvRow = { key: string; value: string };

export const EXTERNAL_KV_COLUMNS = [
  { field: 'key', label: '名称', placeholder: '名称' },
  { field: 'value', label: '值', placeholder: '值' },
] as const;

export function emptyExternalKvRow(): ExternalKvRow {
  return { key: '', value: '' };
}

/** 对象桶 → 编辑行；空对象时保留一行空行 */
export function mapBucketToRows(bucket: unknown): ExternalKvRow[] {
  if (!bucket || typeof bucket !== 'object' || Array.isArray(bucket)) {
    return [emptyExternalKvRow()];
  }
  const entries = Object.entries(bucket as Record<string, unknown>)
    .filter(([k]) => String(k).trim())
    .map(([key, value]) => ({
      key: String(key),
      value: value == null ? '' : String(value),
    }));
  return entries.length ? entries : [emptyExternalKvRow()];
}

/** 编辑行 → 对象桶；空键名丢弃 */
export function rowsToMapBucket(rows: ExternalKvRow[] | null | undefined): Record<string, string> {
  const out: Record<string, string> = {};
  for (const row of rows ?? []) {
    const key = String(row?.key ?? '').trim();
    if (!key) continue;
    out[key] = String(row?.value ?? '');
  }
  return out;
}

export type ExternalRequestValue = {
  headers: Record<string, string>;
  cookies: Record<string, string>;
  query: Record<string, string>;
  body: string;
};

/** 合并节点上的 requestValue 为四桶形态 */
export function normalizeExternalRequestValue(raw: unknown): ExternalRequestValue {
  const rv = raw && typeof raw === 'object' && !Array.isArray(raw)
    ? (raw as Record<string, unknown>)
    : {};
  return {
    headers: rowsToMapBucket(mapBucketToRows(rv.headers)),
    cookies: rowsToMapBucket(mapBucketToRows(rv.cookies)),
    query: rowsToMapBucket(mapBucketToRows(rv.query)),
    body: rv.body == null ? '' : String(rv.body),
  };
}