package com.qualitest.flow.context;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * extract 行落盘开关解析，以及按作用域收集需要回写的顶层键。
 * <p>
 * {@code persist}：未写、null、空串视为 true（需要回写）；
 * 布尔 false，或文本 false / 0 / no（忽略大小写）视为不落盘，只保留本 Run 内存。
 * 收集顶层键时：先扫节点 extracts 配置，若为空再扫本步已应用行；
 * 只收目标作用域匹配且允许 persist 的行，取相对路径第一段作为顶层键。
 */
public final class ExtractPersistSupport {

    private ExtractPersistSupport() {
    }

    /**
     * 判断该 extract 行是否应落盘。
     * 无 persist 字段或值为空时返回 true。
     */
    public static boolean shouldPersist(JSONObject row) {
        if (row == null) {
            return true;
        }
        if (!row.containsKey("persist")) {
            return true;
        }
        Object raw = row.get("persist");
        if (raw == null) {
            return true;
        }
        if (raw instanceof Boolean b) {
            return b;
        }
        String text = StrUtil.trimToEmpty(String.valueOf(raw));
        if (text.isEmpty()) {
            return true;
        }
        return !"false".equalsIgnoreCase(text) && !"0".equals(text) && !"no".equalsIgnoreCase(text);
    }

    /**
     * 收集需要回写的顶层键（保序去重）。
     * 优先读节点 extracts 配置；配置侧一个都没有时再读已应用行。
     *
     * @param extractsConfig 节点上的 extracts 数组，可为 null
     * @param applied        本步已写入内存的抽取结果行，可为 null
     * @param scope          只收集该作用域：{@code asset} 或 {@code env}
     * @param rejectTopKey   可选过滤器；对顶层键返回 true 则跳过（例如 env 的 baseUrl）
     */
    public static Set<String> collectPersistTopKeys(
            JSONArray extractsConfig,
            List<JSONObject> applied,
            String scope,
            Predicate<String> rejectTopKey) {
        Set<String> keys = collectFromRows(extractsConfig, null, scope, rejectTopKey);
        if (keys.isEmpty()) {
            keys = collectFromRows(null, applied, scope, rejectTopKey);
        }
        return keys;
    }

    /** 从配置数组或已应用列表之一收集顶层键（二者只传一侧）。 */
    private static Set<String> collectFromRows(
            JSONArray extractsConfig,
            List<JSONObject> applied,
            String scope,
            Predicate<String> rejectTopKey) {
        Set<String> keys = new LinkedHashSet<>();
        if (extractsConfig != null) {
            for (int i = 0; i < extractsConfig.size(); i++) {
                addTopKeyIfPersist(keys, extractsConfig.getJSONObject(i), scope, rejectTopKey);
            }
            return keys;
        }
        if (applied == null || applied.isEmpty()) {
            return keys;
        }
        for (JSONObject row : applied) {
            addTopKeyIfPersist(keys, row, scope, rejectTopKey);
        }
        return keys;
    }

    /**
     * 若行目标属于指定作用域、允许 persist、相对路径有顶层键且未被拒绝，则加入集合。
     */
    private static void addTopKeyIfPersist(
            Set<String> keys, JSONObject row, String scope, Predicate<String> rejectTopKey) {
        if (row == null || scope == null || scope.isBlank()) {
            return;
        }
        ExtractTargetPath.Resolved target = ExtractTargetPath.resolve(row);
        if (!target.isValid() || !scope.equalsIgnoreCase(target.scope())) {
            return;
        }
        if (!shouldPersist(row)) {
            return;
        }
        String top = DotPathMaps.firstSegment(target.relativePath());
        if (top == null) {
            return;
        }
        if (rejectTopKey != null && rejectTopKey.test(top)) {
            return;
        }
        keys.add(top);
    }
}
