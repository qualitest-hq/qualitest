package com.qualitest.project.support;

import cn.hutool.core.util.StrUtil;
import com.qualitest.project.domain.TestProjectApiGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按分组表拼接口行上的分组点号路径。分组树改名后接口详情跟这张表走。
 */
public final class ApiGroupPathSupport {

    private ApiGroupPathSupport() {
    }

    /**
     * 按分组 id 建索引；空分组或无 id 的行跳过。
     *
     * @param groups 项目分组列表
     * @return id 到分组的映射
     */
    public static Map<Long, TestProjectApiGroup> indexById(List<TestProjectApiGroup> groups) {
        Map<Long, TestProjectApiGroup> byId = new HashMap<>();
        if (groups == null) {
            return byId;
        }
        for (TestProjectApiGroup group : groups) {
            if (group.getApiGroupId() != null) {
                byId.put(group.getApiGroupId(), group);
            }
        }
        return byId;
    }

    /**
     * 从叶子分组向上拼「祖先.父.自身」；找不到分组返回 null。
     *
     * @param groups     项目分组列表
     * @param apiGroupId 叶子或中间分组 id
     * @return 点号路径；无法拼接时为 null
     */
    public static String dottedPath(List<TestProjectApiGroup> groups, Long apiGroupId) {
        return dottedPath(indexById(groups), apiGroupId);
    }

    /**
     * 用已建好的分组索引拼点号路径；找不到分组返回 null。
     *
     * @param byId       分组 id 到分组的映射
     * @param apiGroupId 叶子或中间分组 id
     * @return 点号路径；无法拼接时为 null
     */
    public static String dottedPath(Map<Long, TestProjectApiGroup> byId, Long apiGroupId) {
        if (apiGroupId == null || apiGroupId == 0L || byId.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        Long cursor = apiGroupId;
        int guard = 0;
        while (cursor != null && cursor != 0L && guard++ < 32) {
            TestProjectApiGroup group = byId.get(cursor);
            if (group == null) {
                break;
            }
            if (StrUtil.isNotBlank(group.getGroupName())) {
                names.add(0, group.getGroupName().trim());
            }
            cursor = group.getParentId();
        }
        return names.isEmpty() ? null : String.join(".", names);
    }

    /**
     * 收集 groupId 自身及其子孙分组 id。
     *
     * @param groups     项目分组列表
     * @param apiGroupId 起点分组 id
     * @return 自身加子孙 id；入参为空时返回空列表
     */
    public static List<Long> selfAndDescendantIds(List<TestProjectApiGroup> groups, Long apiGroupId) {
        List<Long> ids = new ArrayList<>();
        if (apiGroupId == null || groups == null) {
            return ids;
        }
        ids.add(apiGroupId);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (TestProjectApiGroup group : groups) {
                if (group == null || group.getApiGroupId() == null || group.getParentId() == null) {
                    continue;
                }
                if (ids.contains(group.getParentId()) && !ids.contains(group.getApiGroupId())) {
                    ids.add(group.getApiGroupId());
                    grew = true;
                }
            }
        }
        return ids;
    }
}
