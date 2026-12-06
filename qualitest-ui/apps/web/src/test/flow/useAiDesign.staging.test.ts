/**
 * 覆盖 AI 设计取图：buildCanvasPersistGraph 默认过滤未确认 Staging，
 * 实画布草稿（applyPersistFilter:false）仍保留 pending 增项。
 */
import { beforeEach, describe, expect, it } from 'vitest';

import { setupFreshPinia } from '@/test/helpers/pinia';
import { buildCanvasPersistGraph } from '@/views/project/testFlow/utils/buildCanvasPersistGraph';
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
