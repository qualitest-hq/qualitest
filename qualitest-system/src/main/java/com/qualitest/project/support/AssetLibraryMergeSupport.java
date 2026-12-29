package com.qualitest.project.support;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.qualitest.project.domain.TestProjectAsset;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目素材库多入口写入的统一合并。
 * 页面改一条用 REPLACE_ENTRY；跑流回写与 MCP upsert 用 MERGE_FIELDS；套模板用 SKIP_EXISTING_KEY。
 */
public final class AssetLibraryMergeSupport {

    public enum Strategy {
        /** 已有同 key 则整条不动 */
        SKIP_EXISTING_KEY,
        /** 已有同 key 时浅合并 value 字段；没有则新增 */
        MERGE_FIELDS,
        /** 已有同 key / 同 id 时整段替换该条 value、remark、key */
        REPLACE_ENTRY
    }

    private AssetLibraryMergeSupport() {
    }

    /**
     * 把 incoming 按策略合并进现有条目列表，返回新列表（不改原列表引用）。
     *
     * @param existing 当前素材条目
     * @param incoming 待写入条目
     * @param strategy 跳过同名、浅合并字段，或整条替换
     * @return 合并后的素材条目
     */
    public static List<TestProjectAsset> merge(
            List<TestProjectAsset> existing,
            List<TestProjectAsset> incoming,
            Strategy strategy) {
        List<TestProjectAsset> out = copyEntries(existing);
        if (incoming == null || incoming.isEmpty() || strategy == null) {
            return out;
        }
        for (TestProjectAsset item : incoming) {
            applyOne(out, item, strategy);
        }
        return out;
    }

    /** 把单条 incoming 按策略写入 entries（就地修改）。 */
    public static void applyOne(List<TestProjectAsset> entries, TestProjectAsset incoming, Strategy strategy) {
        if (entries == null || incoming == null || StrUtil.isBlank(incoming.getKey()) || strategy == null) {
            return;
        }
        TestProjectAsset found = TestProjectVariableEntrySupport.findByKey(entries, incoming.getKey());
        if (found == null && incoming.getId() != null) {
            found = TestProjectVariableEntrySupport.findById(entries, incoming.getId());
        }
        if (found == null) {
            if (incoming.getId() == null) {
                incoming.setId(IdUtil.getSnowflakeNextId());
            }
            if (StrUtil.isBlank(incoming.getUpdateTime())) {
                incoming.setUpdateTime(TestProjectVariableEntrySupport.nowUpdateTime());
            }
            entries.add(incoming);
            return;
        }
        switch (strategy) {
            case SKIP_EXISTING_KEY -> {
                // 同名整条跳过
            }
            case MERGE_FIELDS -> {
                found.setValue(mergeFieldMaps(found.getValue(), incoming.getValue()));
                if (incoming.getRemark() != null) {
                    found.setRemark(incoming.getRemark());
                }
                found.setUpdateTime(TestProjectVariableEntrySupport.nowUpdateTime());
            }
            case REPLACE_ENTRY -> {
                found.setKey(incoming.getKey());
                found.setRemark(incoming.getRemark());
                found.setValue(incoming.getValue());
                found.setUpdateTime(TestProjectVariableEntrySupport.nowUpdateTime());
            }
        }
    }

    /** 两个 value 都是 Map 时浅合并；否则 incoming 覆盖。 */
    @SuppressWarnings("unchecked")
    public static Object mergeFieldMaps(Object existingValue, Object incomingValue) {
        if (!(incomingValue instanceof Map<?, ?> incomingMap)) {
            return incomingValue;
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        if (existingValue instanceof Map<?, ?> prev) {
            merged.putAll((Map<String, Object>) prev);
        }
        for (Map.Entry<?, ?> e : incomingMap.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            merged.put(String.valueOf(e.getKey()), e.getValue());
        }
        return merged;
    }

    private static List<TestProjectAsset> copyEntries(List<TestProjectAsset> existing) {
        List<TestProjectAsset> out = new ArrayList<>();
        if (existing == null) {
            return out;
        }
        for (TestProjectAsset entry : existing) {
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }
}
