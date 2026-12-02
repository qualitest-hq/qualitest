package com.qualitest.plugin.mount;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.manifest.PluginManifest;

import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 项目级挂载的校验与注入。
 * 按说明书 {@code projectMount} 检查必填与正则，再按 {@code inject} 把挂载字段写入环境 config。
 * 本包只写了 {@code inheritFrom} 且自身 {@code inject} 为空时，注入规则改用被继承包的 {@code projectMount}。
 */
public final class ProjectMountSupport {

    private ProjectMountSupport() {
    }

    /**
     * 算出真正用来做 inject 的挂载规格。
     * 若本包声明了 inheritFrom、自身 inject 列表为空，且能加载到被继承包的 projectMount，则改用对方规格；否则用本包规格。
     *
     * @param self     本包的 projectMount，可为 null
     * @param loadById 按插件 id 加载说明书；传 null 时不做继承解析
     */
    public static PluginManifest.ProjectMountSpec resolveInjectSpec(
            PluginManifest.ProjectMountSpec self,
            Function<String, PluginManifest> loadById) {
        if (self == null) {
            return null;
        }
        if (loadById != null
                && self.getInheritFrom() != null && !self.getInheritFrom().isBlank()
                && self.getInject().isEmpty()) {
            PluginManifest owner = loadById.apply(self.getInheritFrom());
            if (owner != null && owner.getProjectMount() != null) {
                return owner.getProjectMount();
            }
        }
        return self;
    }

    /**
     * 先解析 inheritFrom 得到 inject 规格，再把挂载字段写入环境 config。
     * 启用写入与调用拼 config 都调用此方法。
     */
    public static void applyResolvedMountToConfig(
            JSONObject config,
            JSONObject mountObj,
            PluginManifest.ProjectMountSpec self,
            Function<String, PluginManifest> loadById) {
        applyMountToConfig(config, mountObj, resolveInjectSpec(self, loadById));
    }

    /**
     * 按说明书字段声明校验挂载 JSON。
     * 缺必填、或字符串不符合 pattern 时抛出「缺少项目挂载」；字符串字段会 trim 写回。
     *
     * @return 校验后的挂载对象（可能就是入参本身）
     */
    public static JSONObject requireValidMount(PluginManifest.ProjectMountSpec spec, JSONObject mountObj) {
        if (spec == null) {
            return mountObj == null ? new JSONObject() : mountObj;
        }
        JSONObject obj = mountObj == null ? new JSONObject() : mountObj;
        for (PluginManifest.MountField field : spec.getFields()) {
            Object raw = obj.get(field.getName());
            String text = raw == null ? "" : String.valueOf(raw).trim();
            if (field.isRequired() && text.isBlank()) {
                throw new PluginException(PluginErrorCode.PROJECT_MOUNT_REQUIRED,
                        "请先在项目设置配置挂载字段: " + field.getName());
            }
            if (!text.isBlank() && field.getPattern() != null && !field.getPattern().isBlank()) {
                if (!Pattern.compile(field.getPattern()).matcher(text).matches()) {
                    throw new PluginException(PluginErrorCode.PROJECT_MOUNT_REQUIRED,
                            "挂载字段 " + field.getName() + " 格式不合法");
                }
            }
            if (raw instanceof String) {
                obj.put(field.getName(), text);
            }
        }
        return obj;
    }

    /**
     * 按规格里的 inject 列表，把挂载对象中的字段写入环境 config。
     * {@code from} 为挂载 JSON 键，{@code to} 为 config 内点分路径；空值跳过。
     */
    public static void applyMountToConfig(JSONObject config, JSONObject mountObj, PluginManifest.ProjectMountSpec spec) {
        if (config == null || mountObj == null || spec == null) {
            return;
        }
        for (PluginManifest.MountInject inj : spec.getInject()) {
            if (!mountObj.containsKey(inj.getFrom())) {
                continue;
            }
            Object value = mountObj.get(inj.getFrom());
            if (value == null) {
                continue;
            }
            if (value instanceof String s && s.isBlank()) {
                continue;
            }
            putByPath(config, inj.getTo(), value);
        }
    }

    /** 按点分路径写入 JSON 对象。 */
    public static void putByPath(JSONObject root, String path, Object value) {
        if (root == null || path == null || path.isBlank()) {
            return;
        }
        String[] parts = path.split("\\.");
        JSONObject cur = root;
        for (int i = 0; i < parts.length - 1; i++) {
            String key = parts[i];
            JSONObject next = cur.getJSONObject(key);
            if (next == null) {
                next = new JSONObject();
                cur.put(key, next);
            }
            cur = next;
        }
        cur.put(parts[parts.length - 1], value);
    }
}
