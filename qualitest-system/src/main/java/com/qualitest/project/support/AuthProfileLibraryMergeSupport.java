package com.qualitest.project.support;

import cn.hutool.core.util.StrUtil;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * 项目登录配置多入口写入的统一合并。
 * 设置页整表提交用 REPLACE_ALL；套模板按端名跳过；AI/MCP 按 id 替换或追加。
 */
public final class AuthProfileLibraryMergeSupport {

    public enum Strategy {
        /** 用 incoming 整表替换 */
        REPLACE_ALL,
        /** 已有同名端整条跳过，新端追加 */
        SKIP_EXISTING_NAME,
        /** 按 Profile id 替换或追加 */
        MERGE_BY_ID
    }

    private AuthProfileLibraryMergeSupport() {
    }

    /**
     * 把 incoming 按策略合并进现有登录配置，返回新列表（不改原列表引用）。
     *
     * @param existing 当前项目端列表
     * @param incoming 待写入端列表
     * @param strategy 整表替换、按端名跳过，或按 id 替换/追加
     * @return 合并后的端列表
     */
    public static List<ProjectAuthProfile> merge(
            List<ProjectAuthProfile> existing,
            List<ProjectAuthProfile> incoming,
            Strategy strategy) {
        if (strategy == Strategy.REPLACE_ALL) {
            return copy(incoming);
        }
        List<ProjectAuthProfile> out = copy(existing);
        if (incoming == null || incoming.isEmpty() || strategy == null) {
            return out;
        }
        if (strategy == Strategy.SKIP_EXISTING_NAME) {
            for (ProjectAuthProfile item : incoming) {
                if (item == null || StrUtil.isBlank(item.getName())) {
                    continue;
                }
                if (findByName(out, item.getName()) != null) {
                    continue;
                }
                out.add(item);
            }
            return out;
        }
        for (ProjectAuthProfile item : incoming) {
            if (item == null || StrUtil.isBlank(item.getId())) {
                continue;
            }
            int index = indexById(out, item.getId());
            if (index < 0) {
                out.add(item);
            } else {
                out.set(index, item);
            }
        }
        return out;
    }

    /**
     * 按端名查找登录配置；找不到返回 null。
     *
     * @param profiles 端列表
     * @param name     端展示名
     * @return 命中的端；未命中为 null
     */
    public static ProjectAuthProfile findByName(List<ProjectAuthProfile> profiles, String name) {
        if (profiles == null || StrUtil.isBlank(name)) {
            return null;
        }
        String want = name.trim();
        for (ProjectAuthProfile profile : profiles) {
            if (profile != null && want.equals(StrUtil.trim(profile.getName()))) {
                return profile;
            }
        }
        return null;
    }

    private static int indexById(List<ProjectAuthProfile> profiles, String id) {
        String want = id.trim();
        for (int i = 0; i < profiles.size(); i++) {
            ProjectAuthProfile profile = profiles.get(i);
            if (profile != null && want.equals(StrUtil.trim(profile.getId()))) {
                return i;
            }
        }
        return -1;
    }

    private static List<ProjectAuthProfile> copy(List<ProjectAuthProfile> source) {
        List<ProjectAuthProfile> out = new ArrayList<>();
        if (source == null) {
            return out;
        }
        for (ProjectAuthProfile profile : source) {
            if (profile != null) {
                out.add(profile);
            }
        }
        return out;
    }
}
