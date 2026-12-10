package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.flow.context.ExtractTargetPath;
import com.qualitest.flow.context.MustacheScan;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 托管鉴权头占位路径收集，以及 extracts 是否写出这些路径。
 */
public final class ManagedAuthHeaderApplier {

    private ManagedAuthHeaderApplier() {}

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