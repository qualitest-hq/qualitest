/**
 * 覆盖 Staging 摘要定位：
 * 区分图/场景类 kind；找出首个 pending 图单元或场景单元；从 unitId 解析场景 id。
 */
import { describe, expect, it } from 'vitest';

import type { AiStagingUnit } from '@/views/project/testFlow/types/aiStagingTypes';
import {
  findFirstPendingGraphUnit,
  findFirstPendingScenarioUnit,
  resolveScenarioIdFromUnit,
} from '@/views/project/testFlow/composables/useStagingNavigation';
import {
  isGraphStagingKind,
  isScenarioStagingKind,
} from '@/views/project/testFlow/utils/stagingUnitIds';

function unit(partial: Partial<AiStagingUnit> & Pick<AiStagingUnit, 'unitId' | 'kind' | 'status'>): AiStagingUnit {
  return {
    messageId: 'msg-1',
    patchSlice: {},
    ...partial,
  };
}

describe('stagingLocate', () => {
  const units: AiStagingUnit[] = [
    unit({ unitId: 'addNode:n1', kind: 'addNode', status: 'confirmed' }),
    unit({ unitId: 'updateNode:n2', kind: 'updateNode', status: 'pending' }),
    unit({ unitId: 'addScenario:sc2', kind: 'addScenario', status: 'pending' }),
  ];

  it('isGraphStagingKind / isScenarioStagingKind 分类正确', () => {
    expect(isGraphStagingKind('addNode')).toBe(true);
    expect(isScenarioStagingKind('addScenario')).toBe(true);
    expect(isGraphStagingKind('updateScenario')).toBe(false);
  });

  it('findFirstPendingGraphUnit 跳过已确认与非图单元', () => {
    expect(findFirstPendingGraphUnit(units)?.unitId).toBe('updateNode:n2');
  });

  it('findFirstPendingScenarioUnit 返回首个 pending 场景单元', () => {
    expect(findFirstPendingScenarioUnit(units)?.unitId).toBe('addScenario:sc2');
  });

  it('resolveScenarioIdFromUnit 从 unitId 解析场景 id', () => {
    expect(resolveScenarioIdFromUnit(units[2])).toBe('sc2');
  });
});
