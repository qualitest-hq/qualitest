package com.qualitest.flow.context;

import cn.hutool.core.util.IdUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectAsset;
import com.qualitest.project.mapper.TestProjectMapper;
import com.qualitest.project.support.TestProjectAssetSupport;
import com.qualitest.project.support.TestProjectVariableEntrySupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把 HTTP extract 写入 {@code asset.*} 的结果回写到项目素材库。
 * <p>
 * 抽取本身只改本 Run 内存里的 asset 副本；本服务在步骤结束后，
 * 按行上 {@code persist}（缺省 true）把对应素材入口合并进项目 {@code asset_variables}。
 * 合并方式：按入口键浅合并字段 Map，已有入口保留未覆盖字段，没有则新建条目。
 * 落盘异常只打日志，不中断当前 Run。
 */
@Service
public class AssetExtractPersistService {

    private static final Logger log = LoggerFactory.getLogger(AssetExtractPersistService.class);

    private final TestProjectMapper testProjectMapper;

    public AssetExtractPersistService(TestProjectMapper testProjectMapper) {
        this.testProjectMapper = testProjectMapper;
    }

    /**
     * 根据节点 extracts 与已应用行，收集需回写的素材入口键并落盘。
     * 无项目 id、或没有需要回写的入口时直接返回。
     *
     * @param ctx            当前 Run 上下文（读取内存 asset）
     * @param extractsConfig 节点上的 extracts 原始配置
     * @param applied        本步已写入内存的抽取结果行
     */
    public void persistFromExtractConfig(
            FlowRunContext ctx, JSONArray extractsConfig, List<JSONObject> applied) {
        if (ctx == null || ctx.getTestProjectId() == null) {
            return;
        }
        Set<String> entryKeys = ExtractPersistSupport.collectPersistTopKeys(
                extractsConfig, applied, "asset", null);
        if (entryKeys.isEmpty()) {
            return;
        }
        try {
            mergeAndPersist(ctx.getTestProjectId(), ctx.getAsset(), entryKeys);
        } catch (Exception e) {
            log.warn("落盘 asset extract 失败 projectId={}: {}", ctx.getTestProjectId(), e.getMessage());
        }
    }

    /**
     * 将内存 asset 中指定入口的字段 Map 浅合并进项目素材并 update。
     * 入口值必须是非空 Map 才写入；其它类型跳过。
     */
    @SuppressWarnings("unchecked")
    void mergeAndPersist(Long testProjectId, Map<String, Object> assetScope, Set<String> entryKeys) {
        if (assetScope == null || entryKeys.isEmpty()) {
            return;
        }
        String json = testProjectMapper.selectAssetVariablesByTestProjectId(testProjectId);
        List<TestProjectAsset> entries = new ArrayList<>(TestProjectAssetSupport.parseEntries(json));
        boolean changed = false;
        for (String entryKey : entryKeys) {
            Object value = assetScope.get(entryKey);
            if (!(value instanceof Map<?, ?> fieldMap) || fieldMap.isEmpty()) {
                continue;
            }
            TestProjectAsset existing = TestProjectVariableEntrySupport.findByKey(entries, entryKey);
            Map<String, Object> inner = new LinkedHashMap<>();
            if (existing != null && existing.getAssets() != null) {
                Object prev = existing.getAssets().get(entryKey);
                if (prev instanceof Map<?, ?> prevMap) {
                    inner.putAll((Map<String, Object>) prevMap);
                }
            }
            for (Map.Entry<?, ?> e : fieldMap.entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                inner.put(String.valueOf(e.getKey()), e.getValue());
            }
            Map<String, Object> wrapper = new HashMap<>();
            wrapper.put(entryKey, inner);
            if (existing == null) {
                entries.add(TestProjectAsset.builder()
                        .id(IdUtil.getSnowflakeNextId())
                        .key(entryKey)
                        .remark(null)
                        .updateTime(TestProjectVariableEntrySupport.nowUpdateTime())
                        .assets(wrapper)
                        .build());
            } else {
                existing.setAssets(wrapper);
                existing.setUpdateTime(TestProjectVariableEntrySupport.nowUpdateTime());
            }
            changed = true;
        }
        if (!changed) {
            return;
        }
        TestProject row = new TestProject();
        row.setTestProjectId(testProjectId);
        row.setAssetVariables(TestProjectAssetSupport.toJson(
                TestProjectVariableEntrySupport.normalizeEntriesForPersist(entries)));
        testProjectMapper.updateAssetVariables(row);
    }
}
