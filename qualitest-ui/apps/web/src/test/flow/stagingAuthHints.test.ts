/**
 * 测 stagingAuthHints：Diff 请求头字段标签。
 * 单跑：pnpm test stagingAuthHints   （在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest';

import { stagingHeadersFieldLabel } from '@/views/project/testFlow/utils/stagingAuthHints';

describe('stagingAuthHints', () => {
  it('请求头字段固定标签', () => {
    expect(stagingHeadersFieldLabel({ data: {} })).toBe('请求头');
    expect(stagingHeadersFieldLabel({ data: { requestValue: { headers: { Authorization: 'x' } } } })).toBe(
      '请求头',
    );
  });
});