/**
 * 属性面板 JsonPath 试算 + 设计期 schema 门禁；试算左值与跑流 unbox 对齐。
 * 边界：纯函数；trialLeftCases 来自 @flow-fixtures/compare-extract-cases.json。
 * 单跑：pnpm test jsonPathTrial
 */
import { describe, expect, it } from 'vitest';

import { evalCompareRule } from '@/utils/flow/compareRule';
import type { FlowRunContext } from '@/utils/flow/types';
import {
  collectAssertPathDesignIssues,
  extractResponseExample,
  extractResponseSchemaPaths,
  findUpstreamProjectHttpNode,
  formatTrialResult,
  isTrialMissPreview,
  isTrialMissValue,
  pathMatchesSchema,
  previewAssertLeft,
  previewExtractExpr,
  resolveTrialApiId,
} from '@/views/project/testFlow/utils/jsonPathTrial';

import fixture from '@flow-fixtures/compare-extract-cases.json';

/** data 为数组的购物车响应体（无 items 键） */
const cartBody = {
  code: 200,
  data: [{ cartId: '5001', quantity: 3, subtotal: 147 }],
};

const cartResponseConfig = JSON.stringify({
  responses: [
    {
      id: 'r1',
      schema: {
        type: 'object',
        properties: {
          code: { type: 'integer' },
          data: {
            type: 'array',
            items: {
              type: 'object',
              properties: {
                cartId: { type: 'integer' },
                quantity: { type: 'integer' },
                subtotal: { type: 'number' },
              },
            },
          },
        },
      },
      example: { code: 0, data: [{ cartId: 0, quantity: 0, subtotal: 0 }] },
    },
  ],
});

describe('jsonPathTrial design gate helpers', () => {
  it('isTrialMissValue 识别 undefined / null / []', () => {
    expect(isTrialMissValue(undefined)).toBe(true);
    expect(isTrialMissValue(null)).toBe(true);
    expect(isTrialMissValue([])).toBe(true);
    expect(isTrialMissValue(3)).toBe(false);
    expect(isTrialMissValue([3])).toBe(false);
  });

  it('软试算：误写 data.items 为空；正确过滤器单命中解包为标量', () => {
    // 前提：cart 仅一条；过滤器命中 quantity
    // 期望：试算文案是标量 3（与跑流 unbox 一致），不是 [3]
    const bad = previewAssertLeft(cartBody, "http.body.data.items[?(@.cartId=='5001')].quantity");
    const good = previewAssertLeft(cartBody, "http.body.data[?(@.cartId=='5001')].quantity");
    expect(isTrialMissPreview(bad)).toBe(true);
    expect(isTrialMissPreview(good)).toBe(false);
    expect(good).toBe('试算：3');
  });

  it('extract 试算：过滤器单命中解包为标量；多命中保留数组', () => {
    // 前提：cart 仅一条；过滤器命中 quantity
    // 期望：试算文案是标量 3，不是 [3]
    const one = previewExtractExpr(cartBody, "$.data[?(@.cartId=='5001')].quantity");
    expect(one).toBe('试算：3');

    const multiBody = {
      data: [
        { cartId: '5001', quantity: 3 },
        { cartId: '5002', quantity: 1 },
      ],
    };
    const multi = previewExtractExpr(multiBody, '$.data[*].quantity');
    expect(multi).toBe('试算：[3,1]');
  });

  it('extractResponseExample 读取首个 responses[].example', () => {
    const example = extractResponseExample(
      JSON.stringify({
        responses: [{ id: 'r1', example: cartBody }],
      }),
    );
    expect(example).toEqual(cartBody);
  });

  it('extractResponseSchemaPaths / pathMatchesSchema 认过滤器', () => {
    const paths = extractResponseSchemaPaths(cartResponseConfig);
    expect(paths.some((p) => p.includes('quantity'))).toBe(true);
    expect(pathMatchesSchema("data[?(@.cartId=='5001')].quantity", paths)).toBe(true);
    expect(pathMatchesSchema('data[0].notAField', paths)).toBe(false);
  });

  it('findUpstreamProjectHttpNode / resolveTrialApiId 能回溯到上游接口 id', () => {
    const nodes = [
      { id: 'h1', type: 'http', data: { testProjectApiId: '99', callMode: 'project' } },
      { id: 'a1', type: 'assert', data: { rules: [] } },
    ] as any[];
    const edges = [{ id: 'e1', source: 'h1', target: 'a1' }] as any[];
    expect(findUpstreamProjectHttpNode('a1', nodes, edges)?.id).toBe('h1');
    expect(resolveTrialApiId(nodes[1], nodes, edges)).toBe('99');
    expect(resolveTrialApiId(nodes[0], nodes, edges)).toBe('99');
  });

  it('collectAssertPathDesignIssues：.items 硬拦；缺字段/无 schema 静默；过滤器通过', () => {
    // 前提：图含 .items 坏断言、合法过滤器、schema 缺字段三条
    // 期望：仅 .items 进 errors；缺字段与无 schema 均不进 warnings
    const graph = {
      nodes: [
        { id: 'h1', type: 'http', data: { testProjectApiId: '99', callMode: 'project' } },
        {
          id: 'a1',
          type: 'assert',
          data: {
            name: '断言',
            rules: [{ left: "http.body.data.items[?(@.cartId=='5001')].quantity", operator: 'eq', right: '3' }],
          },
        },
        {
          id: 'a2',
          type: 'assert',
          data: {
            name: '好断言',
            rules: [{ left: "http.body.data[?(@.cartId=='5001')].quantity", operator: 'eq', right: '3' }],
          },
        },
        {
          id: 'a3',
          type: 'assert',
          data: {
            name: '缺字段',
            rules: [{ left: 'http.body.data[0].notAField', operator: 'eq', right: '3' }],
          },
        },
      ],
      edges: [
        { id: 'e1', source: 'h1', target: 'a1' },
        { id: 'e2', source: 'h1', target: 'a2' },
        { id: 'e3', source: 'h1', target: 'a3' },
      ],
    };
    const schemaPaths = extractResponseSchemaPaths(cartResponseConfig);
    const hit = collectAssertPathDesignIssues(graph, new Map([['99', schemaPaths]]));
    expect(hit.errors.some((e) => e.includes('.items'))).toBe(true);
    expect(hit.errors.some((e) => e.includes('好断言'))).toBe(false);

    const goodOnly = {
      nodes: [graph.nodes[0], graph.nodes[2]],
      edges: [graph.edges[1]],
    };
    expect(collectAssertPathDesignIssues(goodOnly, new Map([['99', schemaPaths]]))).toEqual({
      errors: [],
    });
    const noSchema = collectAssertPathDesignIssues(graph, new Map([['99', []]]));
    expect(noSchema.errors.some((e) => e.includes('.items'))).toBe(true);
  });
});

type TrialLeftCase = {
  id: string;
  left: string;
  expectedTrialValue: unknown;
  compare?: { operator: string; right: string; expected: boolean };
};

const trialBody = fixture.mockContext.lastResponse.body;
const trialCtx = fixture.mockContext as FlowRunContext;
const trialLeftCases = (fixture as { trialLeftCases: TrialLeftCase[] }).trialLeftCases;

describe('previewAssertLeft（共享 trialLeftCases）', () => {
  it.each(trialLeftCases.map((c) => [c.id, c] as const))(
    'fixture %s 试算值与 expect 一致',
    (_id, c) => {
      // 前提：夹具 mockContext.body + left
      // 期望：解包后展示与 expectedTrialValue 一致；有 compare 时与 evalCompareRule 一致
      expect(previewAssertLeft(trialBody, c.left)).toBe(formatTrialResult(c.expectedTrialValue));
      if (Array.isArray(c.expectedTrialValue) && c.expectedTrialValue.length === 0) {
        expect(isTrialMissPreview(previewAssertLeft(trialBody, c.left))).toBe(true);
      }
      if (c.compare) {
        expect(
          evalCompareRule(
            { left: c.left, operator: c.compare.operator, right: c.compare.right },
            trialCtx,
          ),
        ).toBe(c.compare.expected);
      }
    },
  );
});
