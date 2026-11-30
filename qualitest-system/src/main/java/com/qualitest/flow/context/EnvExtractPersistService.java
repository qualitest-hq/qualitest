package com.qualitest.flow.context;

import cn.hutool.core.util.IdUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.project.domain.TestProjectAsset;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.mapper.TestProjectEnvMapper;
import com.qualitest.project.support.EnvVariableKeys;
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
 * 把 HTTP extract 写入 {@code env.*} 的结果回写到当前测试环境变量。
 * <p>
 * 抽取本身只改本 Run 内存里的 env 副本；本服务在步骤结束后，
 * 按行上 {@code persist}（缺省 true）把对应顶层键合并进环境 {@code env_variables}。
 * 保留键 {@code baseUrl} 永不写入变量表，也绝不改环境表的 {@code env_url} 列。
 * 落盘异常只打日志，不中断当前 Run。
 */
@Service
public class EnvExtractPersistService {

    private static final Logger log = LoggerFactory.getLogger(EnvExtractPersistService.class);

    private final TestProjectEnvMapper testProjectEnvMapper;

    public EnvExtractPersistService(TestProjectEnvMapper testProjectEnvMapper) {
        this.testProjectEnvMapper = testProjectEnvMapper;
    }

    /**
     * 根据节点 extracts 与已应用行，收集需回写的 env 顶层键并落盘。
     * 无环境 id、或没有需要回写的键时直接返回。
     *
     * @param ctx            当前 Run 上下文（读取内存 env）
     * @param extractsConfig 节点上的 extracts 原始配置
     * @param applied        本步已写入内存的抽取结果行
     */
    public void persistFromExtractConfig(
            FlowRunContext ctx, JSONArray extractsConfig, List<JSONObject> applied) {
        if (ctx == null || ctx.getTestProjectEnvId() == null) {
            return;
        }
        Set<String> topKeys = ExtractPersistSupport.collectPersistTopKeys(
                extractsConfig, applied, "env", EnvVariableKeys::isReservedRelativePath);
        if (topKeys.isEmpty()) {
            return;
        }
        try {
            mergeAndPersist(ctx.getTestProjectEnvId(), ctx.getEnv(), topKeys);
        } catch (Exception e) {
            log.warn("落盘 env extract 失败 envId={}: {}", ctx.getTestProjectEnvId(), e.getMessage());
        }
    }

    /**
     * 将内存 env 中指定顶层键合并进环境 {@code env_variables}。
     * 条目结构与素材库条目相同（key + assets 包装）。
     * 新旧值都是 Map 时浅合并字段；否则用新值整体覆盖。
     * 跳过保留键；只更新 variables 字段，不碰 env_url。
     */
    @SuppressWarnings("unchecked")
    void mergeAndPersist(Long testProjectEnvId, Map<String, Object> envScope, Set<String> topKeys) {
        if (envScope == null || topKeys.isEmpty() || testProjectEnvId == null) {
            return;
        }
        TestProjectEnv existingEnv = testProjectEnvMapper.selectTestProjectEnvById(testProjectEnvId);
        if (existingEnv == null) {
            return;
        }
        List<TestProjectAsset> entries = new ArrayList<>(
                TestProjectVariableEntrySupport.parseEntries(existingEnv.getEnvVariables(), false));
        boolean changed = false;
        for (String topKey : topKeys) {
            if (topKey == null || topKey.isBlank() || EnvVariableKeys.isReservedRelativePath(topKey)) {
                continue;
            }
            if (!envScope.containsKey(topKey)) {
                continue;
            }
            Object value = envScope.get(topKey);
            TestProjectAsset existing = TestProjectVariableEntrySupport.findByKey(entries, topKey);
            Object mergedValue = value;
            if (existing != null && existing.getAssets() != null) {
                Object prev = existing.getAssets().get(topKey);
                if (prev instanceof Map<?, ?> prevMap && value instanceof Map<?, ?> nextMap) {
                    Map<String, Object> inner = new LinkedHashMap<>();
                    prevMap.forEach((k, v) -> inner.put(String.valueOf(k), v));
                    nextMap.forEach((k, v) -> inner.put(String.valueOf(k), v));
                    mergedValue = inner;
                }
            }
            Map<String, Object> wrapper = new HashMap<>();
            wrapper.put(topKey, mergedValue);
            if (existing == null) {
                entries.add(TestProjectAsset.builder()
                        .id(IdUtil.getSnowflakeNextId())
                        .key(topKey)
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
        TestProjectEnv patch = new TestProjectEnv();
        patch.setTestProjectEnvId(testProjectEnvId);
        patch.setEnvVariables(TestProjectVariableEntrySupport.toJson(
                TestProjectVariableEntrySupport.normalizeEntriesForPersist(entries)));
        // 动态 SQL 只更新传入字段，避免误清 env_url 等其它列
        testProjectEnvMapper.updateTestProjectEnv(patch);
    }
}
