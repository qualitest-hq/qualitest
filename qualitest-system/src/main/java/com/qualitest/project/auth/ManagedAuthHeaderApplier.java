package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.flow.context.ExtractTargetPath;
import com.qualitest.flow.context.MustacheScan;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 托管鉴权头相关工具。
 * <p>
 * 设计期：只从节点 headers 去掉误落的 profileManaged 行，不在此写入新托管头。
 * 开跑补头由请求构建按接口 auth.mode 处理（none 不加、inherit 用 Profile、override 用接口头），
 * 不因预制接口列表或节点 extracts 而跳过补头。
 * 另提供：从托管头模板 / 项目鉴权配置收集占位路径，以及判断 extracts 是否写出这些路径。
 */
public final class ManagedAuthHeaderApplier {

    private ManagedAuthHeaderApplier() {}

    /**
     * 设计期入口：去掉节点 data 上的 profileManaged 托管行。
     *
     * @return 是否删除了至少一行
     */
    public static boolean stripManagedFromNodeData(Map<String, Object> data) {
        return stripManagedAuthHeaders(data);
    }

    /**
     * 过滤 headers 列表中的 profileManaged 行并写回 data。
     *
     * @return 是否删除了至少一行
     */
    public static boolean stripManagedAuthHeaders(Map<String, Object> data) {
        if (data == null) {
            return false;
        }
        Object raw = data.get("headers");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return false;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        boolean removed = false;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> row = (Map<String, Object>) m;
            if (AuthHeaderResolver.isProfileManaged(row)) {
                removed = true;
                continue;
            }
            rows.add(row);
        }
        if (!removed) {
            return false;
        }
        data.put("headers", rows);
        return true;
    }

    /** 从头值模板双花括号内取出占位路径（小写、保序去重）。 */
    public static Set<String> placeholderPathsInTemplate(String headerValueTemplate) {
        Set<String> out = new LinkedHashSet<>();
        if (StrUtil.isBlank(headerValueTemplate)) {
            return out;
        }
        for (String inner : MustacheScan.listInners(headerValueTemplate)) {
            if (StrUtil.isNotBlank(inner)) {
                out.add(inner.trim().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    /** 汇总项目全部 Profile 托管头模板中的占位路径（小写）。 */
    public static Set<String> placeholderPathsInProjectAuth(ProjectAuthConfig config) {
        Set<String> out = new LinkedHashSet<>();
        if (config == null || config.getAuthProfiles() == null) {
            return out;
        }
        for (ProjectAuthProfile profile : config.getAuthProfiles()) {
            if (profile == null) {
                continue;
            }
            out.addAll(placeholderPathsInTemplate(profile.getHeaderValueTemplate()));
        }
        return out;
    }

    /**
     * 判断 extracts 是否写出了 templatePaths 中的任一路径。
     * 只读行上完整路径 {@code name}（须为 flow|env|asset.…），比较时用小写。
     */
    public static boolean extractsWriteAnyOf(Object rawExtracts, Set<String> templatePaths) {
        if (templatePaths == null || templatePaths.isEmpty() || !(rawExtracts instanceof Iterable<?> list)) {
            return false;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> row)) {
                continue;
            }
            String path = pathWrittenByExtractRow(row);
            if (path != null && templatePaths.contains(path)) {
                return true;
            }
        }
        return false;
    }

    /** 单行 extract 的 {@code name} 解析为小写完整路径；无法解析返回 null。 */
    static String pathWrittenByExtractRow(Map<?, ?> row) {
        if (row == null) {
            return null;
        }
        Object name = row.get("name");
        ExtractTargetPath.Resolved target = ExtractTargetPath.parse(name == null ? null : String.valueOf(name));
        if (!target.isValid()) {
            return null;
        }
        return target.displayPath().toLowerCase(Locale.ROOT);
    }
}
