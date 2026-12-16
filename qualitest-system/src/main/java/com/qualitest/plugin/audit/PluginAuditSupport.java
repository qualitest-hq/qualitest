package com.qualitest.plugin.audit;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 插件审计底稿处理。
 * 负责密钥剥离、文本截断、CLI 标准输出解析、人话主句生成，以及说明书审计模板的占位替换。
 * 模板只做字面替换，不执行插件脚本或表达式。
 */
public final class PluginAuditSupport {

    /** 列表主句最长字符数，超长截断后入库 */
    public static final int HEADLINE_MAX = 512;
    /** 失败说明最长字符数 */
    public static final int ERROR_MAX = 512;
    /** Invoke 入参摘要最长字符数 */
    public static final int ARGS_SUMMARY_MAX = 2000;
    /** stdout / stderr 尾部最长字符数 */
    public static final int TAIL_MAX = 8000;
    /** 解析后 JSON 写入库的最长字符数，超长改成截断占位对象 */
    public static final int JSON_STORE_MAX = 16000;
    /** 数组超过该条数时改成「N 条」占位，避免详情页被超长列表撑开 */
    public static final int ARRAY_PREVIEW_MAX = 8;

    /** 键名像密钥时，落库值改成 *** */
    private static final Pattern SECRET_KEY = Pattern.compile(
            "(?i).*(password|passwd|secret|token|api[_-]?key|access[_-]?key|private[_-]?key|credential|authorization).*");
    /** 允许的模板占位：args / stdout / config 下的点路径 */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(args|stdout|config)\\.([A-Za-z0-9_.]+)\\}\\}");
    /** 模板里出现脚本或非允许占位时整段作废 */
    private static final Pattern UNSAFE_TEMPLATE = Pattern.compile("\\$\\{|<%|\\{\\{(?!args\\.|stdout\\.|config\\.)");

    private PluginAuditSupport() {
    }

    /**
     * 截到上限；空串当 null，便于库字段保持空而不是空白串。
     */
    public static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        String s = text.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max);
    }

    /**
     * 取文本尾部：先把明文密钥打码，再截最后 max 个字符，供 stdout/stderr 落库。
     */
    public static String tail(String text, int max) {
        if (text == null) {
            return null;
        }
        String redacted = redactPlain(text);
        if (redacted.length() <= max) {
            return redacted.isBlank() ? null : redacted;
        }
        return redacted.substring(redacted.length() - max);
    }

    /**
     * 递归剥离对象里的密钥键，值改成 ***。列表和嵌套对象同样处理。
     */
    public static Object redactValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String key = String.valueOf(e.getKey());
                if (isSecretKey(key)) {
                    out.put(key, "***");
                } else {
                    out.put(key, redactValue(e.getValue()));
                }
            }
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(redactValue(item));
            }
            return out;
        }
        if (value instanceof JSONObject obj) {
            return redactValue(obj.to(Map.class));
        }
        if (value instanceof JSONArray arr) {
            return redactValue(arr.toList(Object.class));
        }
        return value;
    }

    /**
     * 把任意对象收成脱敏 JSON 字符串。字符串若本身是 JSON 会先解析再剥密钥。
     * 无法序列化则返回 null。超长 JSON 改成截断占位，避免把半截对象写入库。
     */
    public static String redactJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            Object redacted = redactValue(value instanceof String s ? parseMaybeJson(s) : value);
            return storeJson(redacted);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 明文里像 password=xxx 的片段打码，避免非 JSON 日志把密钥带入库。
     */
    public static String redactPlain(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("(?i)((?:password|passwd|secret|token|api[_-]?key)\\s*[=:]\\s*)([^\\s,;]+)", "$1***");
    }

    /** 键名是否像密钥，匹配则落库时打码。 */
    public static boolean isSecretKey(String key) {
        return key != null && SECRET_KEY.matcher(key).matches();
    }

    /**
     * 解析 CLI 标准输出。
     * 仅当 stdout 是 JSON 对象时：先剥密钥、把过大数组收成条数，再抽出 audit.summary 和整个 audit 对象。
     * 非 JSON、空串或解析失败时各字段为空，调用仍按原始尾部文本保存。
     */
    public static ParsedStdout parseStdout(String stdout) {
        if (stdout == null || stdout.isBlank()) {
            return ParsedStdout.empty();
        }
        try {
            Object parsed = JSON.parse(stdout.trim());
            if (!(parsed instanceof JSONObject obj)) {
                return ParsedStdout.empty();
            }
            // 先脱敏再压数组，后面抽 audit 时用的已是脱敏后的对象
            JSONObject redacted = JSON.parseObject(JSON.toJSONString(redactValue(obj)));
            JSONObject compact = compactJson(redacted);
            String pluginSummary = null;
            String pluginDetail = null;
            Object audit = compact.get("audit");
            if (audit instanceof JSONObject auditObj) {
                pluginSummary = truncate(auditObj.getString("summary"), HEADLINE_MAX);
                pluginDetail = storeJson(auditObj);
            }
            return new ParsedStdout(storeJson(compact), pluginSummary, pluginDetail, compact);
        } catch (RuntimeException e) {
            return ParsedStdout.empty();
        }
    }

    /**
     * 生成 Invoke 列表主句。
     * 优先用 CLI 回包里的 audit.summary；没有则用能力上的审计模板填空；再没有则拼系统默认句。
     * 成败展示仍由落库的 ok 字段决定，本方法只产出句子。
     */
    public static String invokeHeadline(
            String pluginSummary,
            String template,
            String displayName,
            String actionLabel,
            Map<String, Object> args,
            Map<String, Object> config,
            JSONObject stdoutObj,
            boolean ok,
            String errorMessage
    ) {
        if (pluginSummary != null && !pluginSummary.isBlank()) {
            return truncate(pluginSummary, HEADLINE_MAX);
        }
        if (template != null && !template.isBlank()) {
            String filled = fillTemplate(template, args, stdoutObj, config);
            if (filled != null && !filled.isBlank()) {
                return truncate(filled, HEADLINE_MAX);
            }
        }
        return truncate(defaultInvokeHeadline(displayName, actionLabel, args, ok, errorMessage), HEADLINE_MAX);
    }

    /**
     * 系统默认 Invoke 主句，格式为：显示名 · 步骤名 · 关键参数 · 成功/失败。
     * 失败时在句末追加失败说明。
     */
    public static String defaultInvokeHeadline(
            String displayName,
            String actionLabel,
            Map<String, Object> args,
            boolean ok,
            String errorMessage
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(blankTo(displayName, "插件"));
        sb.append(" · ").append(blankTo(actionLabel, "调用"));
        String keys = keyArgs(args);
        if (!keys.isBlank()) {
            sb.append(" · ").append(keys);
        }
        sb.append(" · ").append(ok ? "成功" : "失败");
        if (!ok && errorMessage != null && !errorMessage.isBlank()) {
            sb.append("：").append(errorMessage.trim());
        }
        return sb.toString();
    }

    /**
     * 生命周期默认主句，格式为：动词 + 显示名 · 成功/失败。
     * 失败时在句末追加失败说明。种类无法识别时直接用 kind 原文当动词。
     */
    public static String lifecycleHeadline(String kind, String displayName, boolean ok, String errorMessage) {
        String verb = switch (kind == null ? "" : kind) {
            case "install" -> "安装";
            case "discover" -> "发现登记";
            case "uninstall" -> "卸载";
            case "enable" -> "启用";
            case "disable" -> "停用";
            case "mount" -> "保存挂载";
            case "push_install" -> "推送安装";
            case "push_bind" -> "推送 bind";
            default -> kind == null ? "操作" : kind;
        };
        StringBuilder sb = new StringBuilder(verb);
        if (displayName != null && !displayName.isBlank()) {
            sb.append(' ').append(displayName.trim());
        }
        sb.append(" · ").append(ok ? "成功" : "失败");
        if (!ok && errorMessage != null && !errorMessage.isBlank()) {
            sb.append("：").append(errorMessage.trim());
        }
        return truncate(sb.toString(), HEADLINE_MAX);
    }

    /**
     * 按模板生成主句：只替换 {{args.x}} / {{stdout.x}} / {{config.x}}。
     * 缺值时该占位留空。模板含脚本痕迹则整段作废，返回 null。
     */
    public static String fillTemplate(
            String template,
            Map<String, Object> args,
            JSONObject stdout,
            Map<String, Object> config
    ) {
        if (template == null || template.isBlank()) {
            return null;
        }
        if (UNSAFE_TEMPLATE.matcher(template).find()) {
            return null;
        }
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String ns = m.group(1);
            String path = m.group(2);
            Object value = switch (ns) {
                case "args" -> lookup(args, path);
                case "stdout" -> lookup(stdout, path);
                case "config" -> lookup(config, path);
                default -> null;
            };
            m.appendReplacement(sb, Matcher.quoteReplacement(stringify(value)));
        }
        m.appendTail(sb);
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    /**
     * Invoke 入参摘要：剥密钥后序列化，再截到摘要上限。空入参返回 null。
     */
    public static String argsSummary(Map<String, Object> args) {
        if (args == null || args.isEmpty()) {
            return null;
        }
        return truncate(JSON.toJSONString(redactValue(args)), ARGS_SUMMARY_MAX);
    }

    /**
     * 从 Invoke 入参里挑出适合写进默认主句的关键值，如存档 id、场景 id、库键、bind 别名。
     */
    static String keyArgs(Map<String, Object> args) {
        if (args == null || args.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (String key : List.of("saveId", "scenarioId", "storeKey", "bindAlias", "id")) {
            Object v = args.get(key);
            if (v != null && !String.valueOf(v).isBlank() && !isSecretKey(key)) {
                parts.add(String.valueOf(v));
            }
        }
        return String.join(" ", parts);
    }

    /** 压缩 JSON 对象：过大数组改成条数说明，嵌套对象继续压缩。 */
    private static JSONObject compactJson(JSONObject obj) {
        if (obj == null) {
            return new JSONObject();
        }
        JSONObject out = new JSONObject();
        for (String key : obj.keySet()) {
            Object v = obj.get(key);
            if (v instanceof JSONArray arr) {
                if (arr.size() > ARRAY_PREVIEW_MAX) {
                    out.put(key, arr.size() + " 条");
                } else {
                    out.put(key, compactArray(arr));
                }
            } else if (v instanceof JSONObject child) {
                out.put(key, compactJson(child));
            } else {
                out.put(key, v);
            }
        }
        return out;
    }

    /** 压缩数组元素；嵌套数组同样按预览上限收成条数。 */
    private static JSONArray compactArray(JSONArray arr) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.size(); i++) {
            Object v = arr.get(i);
            if (v instanceof JSONObject child) {
                out.add(compactJson(child));
            } else if (v instanceof JSONArray nested) {
                out.add(nested.size() > ARRAY_PREVIEW_MAX ? nested.size() + " 条" : compactArray(nested));
            } else {
                out.add(v);
            }
        }
        return out;
    }

    /** 按点路径从 Map 或 JSON 对象取值；中途类型不对则返回 null。 */
    private static Object lookup(Object root, String path) {
        if (root == null || path == null || path.isBlank()) {
            return null;
        }
        Object cur = root;
        for (String part : path.split("\\.")) {
            if (cur instanceof Map<?, ?> map) {
                cur = map.get(part);
            } else if (cur instanceof JSONObject obj) {
                cur = obj.get(part);
            } else {
                return null;
            }
        }
        return cur;
    }

    /** 把模板占位值收成可写入主句的文本；对象和数组用 JSON 文本。 */
    private static String stringify(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Map || value instanceof List || value instanceof JSONObject || value instanceof JSONArray) {
            return JSON.toJSONString(value);
        }
        return String.valueOf(value);
    }

    /** 字符串看起来像 JSON 对象或数组时尝试解析，失败则原样返回。 */
    private static Object parseMaybeJson(String text) {
        String t = text.trim();
        if ((t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))) {
            try {
                return JSON.parse(t);
            } catch (RuntimeException e) {
                return text;
            }
        }
        return text;
    }

    private static String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    /**
     * stdout 解析结果。解析失败时各字段为空，stdoutObject 为空对象以便模板继续取值。
     *
     * @param stdoutJson     压缩并脱敏后的 JSON 文本，供详情页展示 CLI 回包
     * @param pluginSummary  CLI 回包 audit.summary，可直接当列表主句
     * @param pluginDetail   CLI 回包整个 audit 对象的 JSON
     * @param stdoutObject   压缩后的对象，供模板取 stdout.x
     */
    public record ParsedStdout(String stdoutJson, String pluginSummary, String pluginDetail, JSONObject stdoutObject) {
        static ParsedStdout empty() {
            return new ParsedStdout(null, null, null, new JSONObject());
        }
    }

    /**
     * 判断审计模板是否安全。空模板视为可用。
     * 含脚本痕迹、非允许占位或 script 标签时返回 false，说明书解析会拒绝该能力。
     */
    public static boolean isSafeAuditTemplate(String template) {
        if (template == null || template.isBlank()) {
            return true;
        }
        return !UNSAFE_TEMPLATE.matcher(template).find()
                && !template.toLowerCase(Locale.ROOT).contains("<script");
    }

    /**
     * 从异常里取失败原因码。插件业务异常用自身原因码；其它异常用调用方传入的兜底码。
     */
    public static String errorCodeOf(Throwable error, String fallback) {
        if (error instanceof PluginException pe && pe.getErrorCode() != null) {
            return pe.getErrorCode().getCode();
        }
        return fallback;
    }

    /** 有显示名用显示名，否则退回 pluginId 等标识，保证主句不为空。 */
    public static String displayNameOf(String displayName, String fallback) {
        if (displayName != null && !displayName.isBlank()) {
            return displayName.trim();
        }
        return fallback;
    }

    /**
     * 把对象序列化成可入库 JSON。超长时不截半截对象，改写成截断标记。
     */
    private static String storeJson(Object value) {
        if (value == null) {
            return null;
        }
        String json = JSON.toJSONString(value);
        if (json != null && json.length() > JSON_STORE_MAX) {
            return "{\"_truncated\":true}";
        }
        return json;
    }
}
