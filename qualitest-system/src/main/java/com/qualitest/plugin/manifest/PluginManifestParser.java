package com.qualitest.plugin.manifest;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditSupport;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 解析插件说明书文本。
 * 先去掉 JSONC 行/块注释再按 JSON 解析；校验 pluginId、pluginVersion、hostVersion、展示名、能力名、
 * 挂点名必须是平台允许的五种之一、挂点 invoke 必须属于本包 capabilities、
 * 有能力时必须有 runtime.cli.bin；失败抛「说明书无效」。
 */
@Component
public class PluginManifestParser {

    /** 插件 id：小写字母开头，可含数字、点、连字符 */
    private static final Pattern PLUGIN_ID = Pattern.compile("^[a-z][a-z0-9.-]*$");
    /** 能力名：同上规则 */
    private static final Pattern CAP_NAME = Pattern.compile("^[a-z][a-z0-9.-]*$");

    /**
     * 解析说明书全文为内存模型。
     * 先去掉注释再解析 JSON；有能力列表时要求 runtime.cli.bin。
     */
    public PluginManifest parse(String jsonc) {
        if (jsonc == null || jsonc.isBlank()) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "说明书为空");
        }
        String json = stripJsonc(jsonc);
        JSONObject root;
        try {
            root = JSON.parseObject(json);
        } catch (Exception e) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "说明书 JSON 解析失败", e);
        }
        if (root == null) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "说明书为空对象");
        }
        String pluginId = root.getString("pluginId");
        String pluginVersion = root.getString("pluginVersion");
        String displayName = root.getString("displayName");
        if (pluginId == null || !PLUGIN_ID.matcher(pluginId).matches()) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "pluginId 非法");
        }
        if (pluginVersion == null || pluginVersion.isBlank()) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "pluginVersion 必填");
        }
        if (displayName == null || displayName.isBlank()) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "displayName 必填");
        }
        PluginManifest.HostVersionSpec hostVersion = parseHostVersion(root.get("hostVersion"));

        List<PluginManifest.Capability> capabilities = parseCapabilities(root.getJSONArray("capabilities"));
        List<PluginManifest.Hook> hooks = parseHooks(root.getJSONArray("hooks"), capabilities);
        PluginManifest.RuntimeSpec runtime = parseRuntime(root.getJSONObject("runtime"), !capabilities.isEmpty());

        Map<String, Object> configSchema = null;
        if (root.get("configSchema") instanceof JSONObject schemaObj) {
            configSchema = schemaObj.to(Map.class);
        }
        Map<String, Object> ui = null;
        if (root.get("ui") instanceof JSONObject uiObj) {
            ui = uiObj.to(Map.class);
        }
        Map<String, Object> ai = null;
        if (root.get("ai") instanceof JSONObject aiObj) {
            ai = aiObj.to(Map.class);
        }

        // 禁止插件间依赖：说明书不得声明 requires / projectMount.inheritFrom
        rejectForbiddenDependencyKeys(root);

        // UI 槽：启用互斥用的裸槽名列表
        List<String> uiSlots = parseUiSlots(root.getJSONArray("uiSlots"));
        PluginManifest.ProjectMountSpec projectMount = parseProjectMount(root.getJSONObject("projectMount"));
        // 未写 productId 的推送制品默认用 runtime.cli.bin
        String defaultProductId = runtime != null && runtime.getCli() != null ? runtime.getCli().getBin() : null;
        List<PluginManifest.PushProduct> pushProducts = parsePushProducts(root.getJSONObject("push"), defaultProductId);
        // true 表示本包可作执行代理通道，启用时须探活 baseUrl
        boolean providesExecChannel = Boolean.TRUE.equals(root.getBoolean("providesExecChannel"));

        return PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion(pluginVersion)
                .hostVersion(hostVersion)
                .displayName(displayName)
                .remarks(root.getString("remarks"))
                .capabilities(capabilities)
                .uiSlots(uiSlots)
                .hooks(hooks)
                .projectMount(projectMount)
                .configSchema(configSchema)
                .pushProducts(pushProducts)
                .providesExecChannel(providesExecChannel)
                .ui(ui)
                .ai(ai)
                .runtime(runtime)
                .rawJson(JSON.toJSONString(root))
                .build();
    }

    /**
     * 拒收已废除的插件间依赖字段。
     * 顶层 requires，或 projectMount.inheritFrom 任一出现即说明书无效。
     */
    private static void rejectForbiddenDependencyKeys(JSONObject root) {
        if (root.containsKey("requires")) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "说明书禁止 requires（插件间不得声明依赖）");
        }
        JSONObject mount = root.getJSONObject("projectMount");
        if (mount != null && mount.containsKey("inheritFrom")) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID,
                    "说明书禁止 projectMount.inheritFrom（挂载须本包自声明）");
        }
    }

    /**
     * 解析说明书 hostVersion。
     * 只接受 JSON 对象：必填正整数 min，可选正整数 max 且不小于 min；拒绝数字简写及其他类型。
     *
     * @param raw 说明书根上的 hostVersion 原值
     * @return 解析后的代际范围
     */
    private PluginManifest.HostVersionSpec parseHostVersion(Object raw) {
        if (raw == null) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "hostVersion 必填");
        }
        if (!(raw instanceof JSONObject obj)) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "hostVersion 须为 {min,max?}");
        }
        if (!obj.containsKey("min") || obj.get("min") == null) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "hostVersion.min 必填");
        }
        int min = requirePositiveInt(obj.get("min"), "hostVersion.min");
        Integer max = null;
        if (obj.containsKey("max") && obj.get("max") != null) {
            max = requirePositiveInt(obj.get("max"), "hostVersion.max");
            if (max < min) {
                throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "hostVersion.max 须 ≥ min");
            }
        }
        return PluginManifest.HostVersionSpec.builder().min(min).max(max).build();
    }

    /** 要求值为 ≥1 的整数（拒绝小数）。 */
    private static int requirePositiveInt(Object raw, String field) {
        if (!(raw instanceof Number num)) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, field + " 须为正整数");
        }
        int v = num.intValue();
        if (v < 1 || (double) v != num.doubleValue()) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, field + " 须为正整数");
        }
        return v;
    }

    /** 解析 capabilities；gate 为 none 时存为 null。 */
    private List<PluginManifest.Capability> parseCapabilities(JSONArray arr) {
        List<PluginManifest.Capability> list = new ArrayList<>();
        if (arr == null) {
            return list;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject o = arr.getJSONObject(i);
            if (o == null) {
                continue;
            }
            String name = o.getString("name");
            if (name == null || !CAP_NAME.matcher(name).matches()) {
                throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "capability.name 非法: " + name);
            }
            String gate = o.getString("gate");
            if (gate != null && (gate.isBlank() || "none".equalsIgnoreCase(gate.trim()))) {
                gate = null;
            }
            // 读取能力上的审计主句模板；空白当未声明
            String auditTemplate = o.getString("auditTemplate");
            if (auditTemplate != null && auditTemplate.isBlank()) {
                auditTemplate = null;
            }
            // 拒绝脚本痕迹和非允许占位，避免模板被当成可执行内容
            if (auditTemplate != null && !PluginAuditSupport.isSafeAuditTemplate(auditTemplate)) {
                throw new PluginException(PluginErrorCode.MANIFEST_INVALID,
                        "capability.auditTemplate 只允许 {{args.x}} / {{stdout.x}} / {{config.x}} 占位: " + name);
            }
            list.add(PluginManifest.Capability.builder()
                    .name(name)
                    .effect(o.getString("effect"))
                    .gate(gate)
                    .auditTemplate(auditTemplate)
                    .build());
        }
        return list;
    }

    /**
     * 解析 hooks 数组。
     * 挂点名必须是 PluginHookName 中的一种；
     * 每条的 invoke 必须是本包 capabilities 里的能力名；order 未写时默认为 100。
     */
    private List<PluginManifest.Hook> parseHooks(JSONArray arr, List<PluginManifest.Capability> capabilities) {
        List<PluginManifest.Hook> list = new ArrayList<>();
        if (arr == null) {
            return list;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject o = arr.getJSONObject(i);
            if (o == null) {
                continue;
            }
            String name = o.getString("name");
            if (PluginHookName.fromCode(name) == null) {
                throw new PluginException(PluginErrorCode.MANIFEST_INVALID,
                        "hooks[].name 非法: " + name + "（允许: " + PluginHookName.allowedLabel() + "）");
            }
            int order = o.getIntValue("order", 100);
            JSONArray invokeArr = o.getJSONArray("invoke");
            List<String> invoke = new ArrayList<>();
            if (invokeArr != null) {
                for (int j = 0; j < invokeArr.size(); j++) {
                    String cap = invokeArr.getString(j);
                    boolean owned = capabilities.stream().anyMatch(c -> c.getName().equals(cap));
                    if (!owned) {
                        throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "hook invoke 不属于本包: " + cap);
                    }
                    invoke.add(cap);
                }
            }
            list.add(PluginManifest.Hook.builder().name(name).order(order).invoke(invoke).build());
        }
        return list;
    }

    /**
     * 解析 projectMount：字段声明与 inject 映射。
     * 二者皆空则视为未声明挂载。
     */
    private PluginManifest.ProjectMountSpec parseProjectMount(JSONObject obj) {
        if (obj == null || obj.isEmpty()) {
            return null;
        }
        List<PluginManifest.MountField> fields = new ArrayList<>();
        JSONArray fieldArr = obj.getJSONArray("fields");
        if (fieldArr != null) {
            for (int i = 0; i < fieldArr.size(); i++) {
                JSONObject f = fieldArr.getJSONObject(i);
                if (f == null || f.getString("name") == null || f.getString("name").isBlank()) {
                    continue;
                }
                fields.add(PluginManifest.MountField.builder()
                        .name(f.getString("name").trim())
                        .required(Boolean.TRUE.equals(f.getBoolean("required")))
                        .pattern(f.getString("pattern"))
                        .build());
            }
        }
        List<PluginManifest.MountInject> inject = new ArrayList<>();
        JSONArray injectArr = obj.getJSONArray("inject");
        if (injectArr != null) {
            for (int i = 0; i < injectArr.size(); i++) {
                JSONObject inj = injectArr.getJSONObject(i);
                if (inj == null) {
                    continue;
                }
                String from = inj.getString("from");
                String to = inj.getString("to");
                if (from == null || from.isBlank() || to == null || to.isBlank()) {
                    continue;
                }
                inject.add(PluginManifest.MountInject.builder().from(from.trim()).to(to.trim()).build());
            }
        }
        if (fields.isEmpty() && inject.isEmpty()) {
            return null;
        }
        return PluginManifest.ProjectMountSpec.builder()
                .fields(fields)
                .inject(inject)
                .build();
    }

    private List<PluginManifest.PushProduct> parsePushProducts(JSONObject push, String defaultProductId) {
        if (push == null) {
            return Collections.emptyList();
        }
        JSONArray arr = push.getJSONArray("products");
        if (arr == null) {
            return Collections.emptyList();
        }
        List<PluginManifest.PushProduct> list = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject o = arr.getJSONObject(i);
            if (o == null) {
                continue;
            }
            String productId = o.getString("productId");
            if (productId == null || productId.isBlank()) {
                productId = defaultProductId;
            }
            if (productId == null || productId.isBlank()) {
                continue;
            }
            String artifact = o.getString("artifact");
            String artifactWin = o.getString("artifactWin");
            if ((artifact == null || artifact.isBlank()) && (artifactWin == null || artifactWin.isBlank())) {
                continue;
            }
            list.add(PluginManifest.PushProduct.builder()
                    .productId(productId.trim())
                    .artifact(artifact)
                    .artifactWin(artifactWin)
                    .build());
        }
        return list;
    }

    /**
     * 解析 runtime 对象。
     * 说明书声明了能力时必须含 cli.bin；pingArgs 缺省为 ["ping"]；argMap 为 Invoke 入参键到 CLI 开关的映射。
     */
    private PluginManifest.RuntimeSpec parseRuntime(JSONObject runtime, boolean hasCapabilities) {
        if (!hasCapabilities) {
            return null;
        }
        if (runtime == null) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "有运行能力时 runtime 必填");
        }
        JSONObject cliObj = runtime.getJSONObject("cli");
        if (cliObj == null || cliObj.getString("bin") == null || cliObj.getString("bin").isBlank()) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "runtime.cli.bin 必填");
        }
        List<String> pingArgs = new ArrayList<>();
        JSONArray ping = cliObj.getJSONArray("pingArgs");
        if (ping != null) {
            for (int i = 0; i < ping.size(); i++) {
                pingArgs.add(ping.getString(i));
            }
        } else {
            pingArgs.add("ping");
        }
        Map<String, String> argMap = new LinkedHashMap<>();
        JSONObject argMapObj = cliObj.getJSONObject("argMap");
        if (argMapObj != null) {
            for (String key : argMapObj.keySet()) {
                String val = argMapObj.getString(key);
                if (key != null && !key.isBlank() && val != null && !val.isBlank()) {
                    argMap.put(key.trim(), val.trim());
                }
            }
        }
        PluginManifest.CliSpec cli = PluginManifest.CliSpec.builder()
                .bin(cliObj.getString("bin").trim())
                .pingArgs(pingArgs)
                .argMap(argMap)
                .build();
        return PluginManifest.RuntimeSpec.builder().cli(cli).build();
    }

    /** 解析 uiSlots 数组为去重后的裸槽名列表；缺省为空列表。 */
    private List<String> parseUiSlots(JSONArray uiSlots) {
        Set<String> slots = new LinkedHashSet<>();
        if (uiSlots == null) {
            return new ArrayList<>();
        }
        for (String raw : readStringList(uiSlots)) {
            if (raw != null && !raw.isBlank()) {
                slots.add(raw.trim());
            }
        }
        return new ArrayList<>(slots);
    }

    private static List<String> readStringList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr == null) {
            return list;
        }
        for (int i = 0; i < arr.size(); i++) {
            String s = arr.getString(i);
            if (s != null && !s.isBlank()) {
                list.add(s.trim());
            }
        }
        return list;
    }

    /**
     * 去掉 JSONC 中的行注释与块注释，字符串字面量内的斜杠不处理。
     */
    static String stripJsonc(String input) {
        StringBuilder out = new StringBuilder(input.length());
        boolean inString = false;
        boolean escape = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            char next = i + 1 < input.length() ? input.charAt(i + 1) : '\0';
            if (inString) {
                out.append(c);
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
                out.append(c);
                continue;
            }
            if (c == '/' && next == '/') {
                i += 2;
                while (i < input.length() && input.charAt(i) != '\n') {
                    i++;
                }
                if (i < input.length()) {
                    out.append('\n');
                }
                continue;
            }
            if (c == '/' && next == '*') {
                i += 2;
                while (i + 1 < input.length() && !(input.charAt(i) == '*' && input.charAt(i + 1) == '/')) {
                    i++;
                }
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }
}
