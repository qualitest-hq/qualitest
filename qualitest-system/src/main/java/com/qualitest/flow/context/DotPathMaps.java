package com.qualitest.flow.context;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 点分路径在 Map 对象树上的嵌套读写。
 * <p>
 * 供 extract 写入、占位符读取、Script {@code setAsset}/{@code getAsset} 等共用。
 * 路径按 {@code .} 切段；空段跳过。
 */
public final class DotPathMaps {

    private DotPathMaps() {
    }

    /**
     * 按点分路径写入。
     * 中间段若不存在或不是 Map，则新建 LinkedHashMap；已有 Map 则拷贝后再下钻，避免改坏共享引用。
     * 末段写入 {@code value}。根或整路径空白时不写。
     */
    public static void put(Map<String, Object> root, String dotPath, Object value) {
        if (root == null || dotPath == null || dotPath.isBlank()) {
            return;
        }
        String[] segments = dotPath.trim().split("\\.");
        Map<String, Object> cursor = root;
        for (int i = 0; i < segments.length - 1; i++) {
            String seg = segments[i];
            if (seg == null || seg.isEmpty()) {
                continue;
            }
            Object next = cursor.get(seg);
            Map<String, Object> child;
            if (next instanceof Map<?, ?> m) {
                child = new LinkedHashMap<>();
                m.forEach((k, v) -> child.put(String.valueOf(k), v));
            } else {
                child = new LinkedHashMap<>();
            }
            cursor.put(seg, child);
            cursor = child;
        }
        String leaf = segments[segments.length - 1];
        if (leaf != null && !leaf.isEmpty()) {
            cursor.put(leaf, value);
        }
    }

    /**
     * 从根对象按点分下钻取值。
     * 路径空白返回 {@code root} 本身；中途不是 Map 或键不存在则返回 null。
     */
    public static Object get(Object root, String dotPath) {
        if (dotPath == null || dotPath.isBlank()) {
            return root;
        }
        Object cur = root;
        for (String part : dotPath.trim().split("\\.")) {
            if (part == null || part.isEmpty()) {
                continue;
            }
            if (!(cur instanceof Map<?, ?> map)) {
                return null;
            }
            cur = map.get(part);
            if (cur == null) {
                return null;
            }
        }
        return cur;
    }

    /**
     * 取点分路径的第一段（素材入口名或 env/flow 顶层键）。
     * 无点则整段即第一段；空白返回 null。
     */
    public static String firstSegment(String dotPath) {
        if (dotPath == null || dotPath.isBlank()) {
            return null;
        }
        String trimmed = dotPath.trim();
        int dot = trimmed.indexOf('.');
        String head = dot < 0 ? trimmed : trimmed.substring(0, dot);
        return head.isEmpty() ? null : head;
    }
}
