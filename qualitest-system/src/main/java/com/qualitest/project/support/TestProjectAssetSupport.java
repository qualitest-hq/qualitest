package com.qualitest.project.support;

import cn.hutool.core.util.StrUtil;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectAsset;
import com.qualitest.project.params.TestProjectAssetParams;
import com.qualitest.project.params.TestProjectAssetSaveParams;
import com.qualitest.project.result.TestProjectAssetResult;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 项目素材库工具类
 *
 * @author qualitest
 */
public final class TestProjectAssetSupport {

    private TestProjectAssetSupport() {
    }

    /**
     * 解析项目素材 JSON 为条目列表
     *
     * @param assetVariablesJson 素材库 JSON 文本
     * @return 素材条目列表
     */
    public static List<TestProjectAsset> parseEntries(String assetVariablesJson) {
        return TestProjectVariableEntrySupport.parseEntries(assetVariablesJson);
    }

    /**
     * 将素材条目列表序列化为 JSON 数组文本
     *
     * @param entries 素材条目列表
     * @return JSON 字符串
     */
    public static String toJson(List<TestProjectAsset> entries) {
        return TestProjectVariableEntrySupport.toJson(entries);
    }

    /**
     * 获取当前更新时间字符串（yyyy-MM-dd HH:mm:ss）
     *
     * @return 格式化后的当前时间
     */
    public static String nowUpdateTime() {
        return TestProjectVariableEntrySupport.nowUpdateTime();
    }

    /**
     * 校验素材新增或修改入参（项目 ID、键名必填及 ID 合法性）
     *
     * @param params   保存入参
     * @param isUpdate 是否为修改场景
     */
    public static void validateSaveParams(TestProjectAssetSaveParams params, boolean isUpdate) {
        if (params == null || params.getTestProjectId() == null) {
            throw new ServiceException("请指定测试项目");
        }
        if (StrUtil.isBlank(params.getKey())) {
            throw new ServiceException("素材 key 不能为空");
        }
        params.setKey(params.getKey().trim());
        if (isUpdate && params.getId() == null) {
            throw new ServiceException("修改素材须指定条目 id");
        }
        if (!isUpdate && params.getId() != null) {
            throw new ServiceException("新增素材不应携带 id");
        }
    }

    /**
     * 校验素材键名在列表内唯一（修改时排除自身 ID）
     *
     * @param entries   现有素材条目列表
     * @param key       待校验键名
     * @param excludeId 需排除的条目 ID，可空
     */
    public static void assertKeyUnique(List<TestProjectAsset> entries, String key, Long excludeId) {
        TestProjectVariableEntrySupport.assertKeyUnique(entries, key, excludeId);
    }

    /**
     * 按条目 ID 查找素材
     *
     * @param entries 素材条目列表
     * @param id      条目 ID
     * @return 匹配条目，未找到返回 null
     */
    public static TestProjectAsset findById(List<TestProjectAsset> entries, Long id) {
        return TestProjectVariableEntrySupport.findById(entries, id);
    }

    /**
     * 按键名查找素材
     *
     * @param entries 素材条目列表
     * @param key     素材键名
     * @return 匹配条目，未找到返回 null
     */
    public static TestProjectAsset findByKey(List<TestProjectAsset> entries, String key) {
        return TestProjectVariableEntrySupport.findByKey(entries, key);
    }

    /**
     * 将素材条目实体转换为返回结果对象
     *
     * @param entry         素材条目
     * @param testProjectId 所属测试项目 ID
     * @return 素材结果对象
     */
    public static TestProjectAssetResult toResult(TestProjectAsset entry, Long testProjectId) {
        return TestProjectAssetResult.builder()
                .id(entry.getId())
                .testProjectId(testProjectId)
                .key(entry.getKey())
                .remark(entry.getRemark())
                .updateTime(entry.getUpdateTime())
                .value(entry.getValue())
                .build();
    }

    /**
     * 按查询条件过滤素材列表，并按更新时间倒序排列
     *
     * @param entries       素材条目列表
     * @param testProjectId 所属测试项目 ID
     * @param params        查询条件，可空
     * @return 过滤排序后的素材结果列表
     */
    public static List<TestProjectAssetResult> filterAndSort(
            List<TestProjectAsset> entries,
            Long testProjectId,
            TestProjectAssetParams params) {
        return entries.stream()
                .filter(e -> matchFilter(e, params))
                .sorted(Comparator.comparing(
                        TestProjectAsset::getUpdateTime,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(e -> toResult(e, testProjectId))
                .collect(Collectors.toList());
    }

    /**
     * 判断单条素材是否满足键名与备注模糊查询条件
     */
    private static boolean matchFilter(TestProjectAsset entry, TestProjectAssetParams params) {
        if (params == null) {
            return true;
        }
        if (StrUtil.isNotBlank(params.getKey())
                && (entry.getKey() == null || !entry.getKey().contains(params.getKey()))) {
            return false;
        }
        if (StrUtil.isNotBlank(params.getRemark())) {
            String remark = entry.getRemark();
            return remark != null && remark.contains(params.getRemark());
        }
        return true;
    }

    /**
     * 根据保存入参构建新的素材条目
     *
     * @param params 保存入参
     * @param id     新生成的条目 ID
     * @return 新素材条目
     */
    public static TestProjectAsset buildNewEntry(TestProjectAssetSaveParams params, Long id) {
        return TestProjectVariableEntrySupport.buildNewEntry(params, id);
    }

    /**
     * 将保存入参中的键名、备注与值更新到已有素材条目
     *
     * @param existing 已有素材条目
     * @param params   保存入参
     */
    public static void applyUpdate(TestProjectAsset existing, TestProjectAssetSaveParams params) {
        TestProjectVariableEntrySupport.applyUpdate(existing, params);
    }

    /**
     * 收集素材条目列表中所有 file 类型对象的对象键
     *
     * @param entries 素材条目列表
     * @return 去重后的对象键集合
     */
    public static Set<String> collectFileObjectKeys(List<TestProjectAsset> entries) {
        Set<String> keys = new LinkedHashSet<>();
        if (entries == null) {
            return keys;
        }
        for (TestProjectAsset entry : entries) {
            if (entry != null) {
                collectFileObjectKeysFromNode(entry.getValue(), keys);
            }
        }
        return keys;
    }

    /**
     * 递归遍历变量值节点，提取其中 file 类型对象的 objectKey
     */
    private static void collectFileObjectKeysFromNode(Object node, Set<String> out) {
        if (node instanceof Map<?, ?> map) {
            if ("file".equals(map.get("type"))) {
                Object keyObj = map.get("objectKey");
                if (keyObj instanceof String s && !s.isBlank()) {
                    out.add(s.trim());
                }
                return;
            }
            for (Object v : map.values()) {
                collectFileObjectKeysFromNode(v, out);
            }
        } else if (node instanceof Collection<?> col) {
            for (Object item : col) {
                collectFileObjectKeysFromNode(item, out);
            }
        }
    }

}
