package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSON;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 把 json / urlencoded / text / xml 请求体收成发出前的字符串，并给出缺省 Content-Type。
 * 调试台装箱与跑流组包共用。文件类 body 不走这里。
 * keepPlaceholders 为 true 时 {{…}} 原样保留，供调试台随后在浏览器里替换。
 */
public final class HttpBodyPacker {

    private HttpBodyPacker() {
    }

    /**
     * 装箱结果。
     *
     * @param kind        正文种类：json / urlencoded / raw
     * @param raw         可直接发出的正文字符串
     * @param contentType 缺省 Content-Type
     */
    public record PackedBody(String kind, String raw, String contentType) {
    }

    /**
     * 按 body.mode 装箱。GET/HEAD、none、空 mode、form-data、binary 返回 null。
     *
     * @param method            HTTP 方法
     * @param bodyMode          请求体 mode
     * @param jsonBody          JSON 对象或已序列化文本
     * @param urlencodedRows    urlencoded 参数行
     * @param textBody          text / xml 正文
     * @param keepPlaceholders  true 时 {{…}} 原样保留
     * @return 装箱结果；无需正文时为 null
     */
    public static PackedBody pack(
            String method,
            String bodyMode,
            Object jsonBody,
            List<Map<String, Object>> urlencodedRows,
            String textBody,
            boolean keepPlaceholders) {
        String verb = method == null ? "GET" : method.trim().toUpperCase();
        if ("GET".equals(verb) || "HEAD".equals(verb)) {
            return null;
        }
        String mode = bodyMode == null ? "" : bodyMode.trim().toLowerCase();
        if (mode.isEmpty() || "none".equals(mode)) {
            return null;
        }
        return switch (mode) {
            case "json" -> packJson(jsonBody);
            case "x-www-form-urlencoded", "urlencoded" -> packUrlencoded(urlencodedRows, keepPlaceholders);
            case "text" -> new PackedBody("raw", textBody == null ? "" : textBody, "text/plain");
            case "xml" -> new PackedBody("raw", textBody == null ? "" : textBody, "application/xml");
            default -> null;
        };
    }

    /** JSON 装箱：空值写成 {@code {}}，对象序列化成文本，缺省 Content-Type 为 application/json。 */
    static PackedBody packJson(Object jsonBody) {
        String raw;
        if (jsonBody == null) {
            raw = "{}";
        } else if (jsonBody instanceof String s) {
            raw = s.isBlank() ? "{}" : s;
        } else {
            raw = JSON.toJSONString(jsonBody);
        }
        return new PackedBody("json", raw, "application/json");
    }

    /**
     * urlencoded 装箱：跳过禁用行和空名行，按 name=value 用 & 拼接。
     * 缺省 Content-Type 为 application/x-www-form-urlencoded。
     */
    static PackedBody packUrlencoded(List<Map<String, Object>> rows, boolean keepPlaceholders) {
        StringBuilder sb = new StringBuilder();
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                if (row == null || Boolean.FALSE.equals(row.get("_enabled"))) {
                    continue;
                }
                Object nameObj = row.get("name");
                String name = nameObj == null ? "" : String.valueOf(nameObj).trim();
                if (name.isEmpty()) {
                    continue;
                }
                Object valueObj = row.get("value");
                String value = valueObj == null ? "" : String.valueOf(valueObj);
                if (!sb.isEmpty()) {
                    sb.append('&');
                }
                sb.append(encodeForm(name, keepPlaceholders));
                sb.append('=');
                sb.append(encodeForm(value, keepPlaceholders));
            }
        }
        return new PackedBody("urlencoded", sb.toString(), "application/x-www-form-urlencoded");
    }

    /** 表单编码：UTF-8 百分号；空格为 +。keepPlaceholders 时花括号片段不编码。 */
    public static String encodeForm(String text, boolean keepPlaceholders) {
        String value = text == null ? "" : text;
        if (!keepPlaceholders || !value.contains("{{")) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
        StringBuilder out = new StringBuilder();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{\\{[^{}]*}}").matcher(value);
        int last = 0;
        while (m.find()) {
            out.append(URLEncoder.encode(value.substring(last, m.start()), StandardCharsets.UTF_8));
            out.append(m.group());
            last = m.end();
        }
        out.append(URLEncoder.encode(value.substring(last), StandardCharsets.UTF_8));
        return out.toString();
    }

    /** 头里还没有 Content-Type 时写入缺省值。 */
    public static void putDefaultContentType(Map<String, String> headers, PackedBody packed) {
        if (headers == null || packed == null || packed.contentType() == null) {
            return;
        }
        for (String key : headers.keySet()) {
            if (key != null && key.equalsIgnoreCase("Content-Type")) {
                return;
            }
        }
        headers.put("Content-Type", packed.contentType());
    }
}
