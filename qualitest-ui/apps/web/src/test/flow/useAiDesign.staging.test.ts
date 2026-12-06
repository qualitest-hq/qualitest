/**
 * 测 buildCanvasPersistGraph：AI 设计请求排除未 confirm 的 Staging。
 * 边界：Pinia 内存态，无真实 API 调用。
 * 单跑：pnpm test useAiDesign.staging
 */
import { beforeEach, describe, expect, it } from 'vitest';

import { setupFreshPinia } from '@/test/helpers/pinia';
import { buildCanvasPersistGraph } from '@/views/project/testFlow/composables/buildCanvasPersistGraph';
import type { FlowDesignPatch } from '@/views/project/testFlow/types/aiDesignTypes';
import { useAiStagingStore } from '@/views/project/testFlow/stores/aiStagingStore';
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore';

describe('AI design graph_json staging filter', () => {
  beforeEach(() => {
    setupFreshPinia();
  });

  it('pending addNode 不出现在设计请求 graph_json 中', () => {
    const canvasStore = useFlowCanvasStore();
    const stagingStore = useAiStagingStore();

    const patch: FlowDesignPatch = {
      addNodes: [{ id: '9001', type: 'http', data: { name: '暂存' } }],
    };
    const ctx = {
      nodes: [],
      edges: [],
      runConfig: {
        activeScenarioId: 'sc1',
        scenarios: [{ id: 'sc1', name: '默认', envId: '', inSeed: {} }],
      },
    };

    stagingStore.hydrateStagingFromPatch('msg-1', patch, ctx);
    canvasStore.nodes = [
      {
        id: '9001',
        type: 'http',
        position: { x: 0, y: 0 },
        data: { name: '暂存' },
      },
    ];

    const withStaging = buildCanvasPersistGraph({ applyPersistFilter: false });
    const filtered = buildCanvasPersistGraph();

    expect(withStaging.nodes.some((n) => n.id === '9001')).toBe(true);
    expect(filtered.nodes.some((n) => n.id === '9001')).toBe(false);
  });
});
