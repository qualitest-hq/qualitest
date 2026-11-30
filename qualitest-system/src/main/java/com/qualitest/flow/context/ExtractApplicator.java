package com.qualitest.flow.context;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.session.SetCookieParser;
import com.qualitest.project.support.EnvVariableKeys;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 执行 HTTP 节点 {@code data.extracts[]}：从响应取值并写入运行时上下文。
 * <p>
 * 每行 {@code name} 必须是完整路径 {@code flow|env|asset.…}，按点嵌套写入对应桶。
 * {@code env.baseUrl}（及以其为首段的相对路径）跳过，不写内存。
 * 来源 {@code from}：body（JsonPath）、header、setCookie、status；其它 from 取值为 null。
 */
public final class ExtractApplicator {

    private ExtractApplicator() {
    }

    /**
     * 按 extracts 列表抽取并写入上下文。
     *
     * @return 已应用项列表：每项含 name（完整路径）、scope、value；原行有 persist 时原样带回
     */
    public static List<JSONObject> apply(JSONArray extracts, FlowRunContext ctx, FlowRunContext.HttpResponseSnapshot response) {
        List<JSONObject> applied = new ArrayList<>();
        if (extracts == null || response == null || ctx == null) {
            return applied;
        }
        for (int i = 0; i < extracts.size(); i++) {
            JSONObject ex = extracts.getJSONObject(i);
            if (ex == null) {
                continue;
            }
            ExtractTargetPath.Resolved target = ExtractTargetPath.resolve(ex);
            if (!target.isValid()) {
                continue;
            }
            if ("env".equals(target.scope()) && EnvVariableKeys.isReservedRelativePath(target.relativePath())) {
                continue;
            }

            Object val = resolveExtractValue(ex, response);
            writeExtractValue(ctx, target, val);

            JSONObject row = new JSONObject();
            row.put("name", target.displayPath());
            row.put("scope", target.scope());
            if (ex.containsKey("persist")) {
                row.put("persist", ex.get("persist"));
            }
            row.put("value", val);
            applied.add(row);
        }
        return applied;
    }

    /** 按 from 从响应快照取值；缺省 from 为 body。 */
    private static Object resolveExtractValue(JSONObject ex, FlowRunContext.HttpResponseSnapshot response) {
        String from = ex.getString("from");
        if (from == null) {
            from = "body";
        }
        return switch (from) {
            case "body" -> CompareRuleEvaluator.unboxSingleton(
                    PlaceholderResolver.simpleJsonPath(response.getBody(), ex.getString("expr")));
            case "header" -> resolveHeaderValue(response.getHeaders(), ex.getString("expr"));
            case "setCookie" -> SetCookieParser.findCookieValue(response.getHeaders(), ex.getString("expr"));
            case "status" -> response.getStatus();
            default -> null;
        };
    }

    /** 按头名取值，大小写不敏感。 */
    private static Object resolveHeaderValue(Map<String, Object> headers, String expr) {
        if (headers == null || expr == null || expr.isEmpty()) {
            return null;
        }
        if (headers.containsKey(expr)) {
            return headers.get(expr);
        }
        String lower = expr.toLowerCase();
        for (Map.Entry<String, Object> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().toLowerCase().equals(lower)) {
                return e.getValue();
            }
        }
        return null;
    }

    /** 按目标作用域取对应 Map，再按相对路径点分写入。 */
    private static void writeExtractValue(FlowRunContext ctx, ExtractTargetPath.Resolved target, Object val) {
        Object stored = val != null ? val : null;
        Map<String, Object> root = switch (target.scope()) {
            case "flow" -> ctx.getFlow();
            case "env" -> ctx.getEnv();
            case "asset" -> ctx.getAsset();
            default -> null;
        };
        if (root == null) {
            return;
        }
        DotPathMaps.put(root, target.relativePath(), stored);
    }
}
