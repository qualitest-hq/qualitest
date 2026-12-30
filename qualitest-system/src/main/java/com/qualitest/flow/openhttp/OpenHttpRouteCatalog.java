package com.qualitest.flow.openhttp;

import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.model.FlowNodeType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 开放 HTTP 路由规则。
 * 负责 method / path 规范化、从请求 URI 抽出业务 path、判断平台保留 path，
 * 以及从单张流图解析 HTTP 入口。不查库，也不做全站定位。
 * method 为空视为 GET；path 统一补前导 /，并去掉多余尾 /。
 */
public final class OpenHttpRouteCatalog {

    private OpenHttpRouteCatalog() {}

    /** HTTP 方法：去掉首尾空白并转大写；空串视为 GET */
    public static String normalizeMethod(String method) {
        if (method == null || method.isBlank()) {
            return "GET";
        }
        return method.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * 路径规范化：空值得到空串；去掉 query 与 fragment；补前导 /；
     * 把连续 / 收成一个；去掉末尾多余 /（根路径保留为 /）。
     * 路径大小写保持原样。
     */
    public static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String p = path.trim();
        // 登记值和请求值都只按纯 path 比较，查询串不参与匹配
        int query = p.indexOf('?');
        if (query >= 0) {
            p = p.substring(0, query);
        }
        int fragment = p.indexOf('#');
        if (fragment >= 0) {
            p = p.substring(0, fragment);
        }
        p = p.trim();
        if (p.isEmpty()) {
            return "";
        }
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.contains("//")) {
            p = p.replace("//", "/");
        }
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    /**
     * 从请求 URI 抽出业务 path：先去掉应用 contextPath，再做路径规范化。
     * URI 为空时按根路径 / 处理。
     */
    public static String businessPath(String requestUri, String contextPath) {
        String uri = requestUri == null ? "" : requestUri;
        String ctx = contextPath == null ? "" : contextPath;
        if (!ctx.isEmpty() && uri.startsWith(ctx)) {
            uri = uri.substring(ctx.length());
        }
        if (uri.isEmpty()) {
            uri = "/";
        }
        return normalizePath(uri);
    }

    /**
     * 平台保留前缀。登录口、管理接口、文档口、静态资源和旧开放前缀都不能登记成开放路由。
     */
    private static final List<String> RESERVED_PREFIXES = List.of(
            "/login", "/register", "/captchaImage", "/logout",
            "/project", "/api/project", "/system", "/monitor", "/dashboard",
            "/ai", "/common", "/test", "/profile", "/open-http",
            "/swagger-ui", "/swagger-ui.html", "/v3/api-docs", "/druid");

    /**
     * 判断业务 path 是否占用平台保留前缀。
     * 空 path、根路径、静态后缀，以及保留前缀本身或其子路径，都视为保留。
     * 保留 path 不得登记为开放路由，也不得因此匿名放行。
     */
    public static boolean reserved(String path) {
        String p = normalizePath(path);
        if (p.isEmpty() || "/".equals(p)) {
            return true;
        }
        if (p.endsWith(".html") || p.endsWith(".css") || p.endsWith(".js")) {
            return true;
        }
        for (String prefix : RESERVED_PREFIXES) {
            if (p.equals(prefix) || p.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    /** 按节点 id 在图中查找节点，找不到返回 null */
    public static GraphNode findNode(GraphJson graph, String nodeId) {
        if (graph == null || graph.getNodes() == null || nodeId == null) {
            return null;
        }
        for (GraphNode node : graph.getNodes()) {
            if (node != null && nodeId.equals(node.getId())) {
                return node;
            }
        }
        return null;
    }

    /**
     * 把 HTTP 入口节点转成路由对象。
     * 节点为空或类型不是 HTTP 入口时返回 null。
     * method / path 会先规范化；envId 解析失败时记为 null。
     */
    static OpenHttpRoute toRoute(Long testProjectId, Long testFlowId, GraphJson graph, GraphNode node) {
        if (node == null || !FlowNodeType.HTTP_ENTRY.matches(node.getType())) {
            return null;
        }
        Map<String, Object> data = node.getData() != null ? node.getData() : Map.of();
        return new OpenHttpRoute(
                testProjectId,
                testFlowId,
                node.getId(),
                normalizeMethod(stringVal(data.get("method"))),
                normalizePath(stringVal(data.get("path"))),
                parseLong(data.get("envId")),
                graph);
    }

    /** 把节点字段收成去空白字符串；空值得到空串 */
    private static String stringVal(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim();
    }

    /** 把节点字段收成 Long；无法解析时返回 null */
    private static Long parseLong(Object raw) {
        if (raw instanceof Number n) {
            return n.longValue();
        }
        if (raw == null || String.valueOf(raw).isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 从单张图解析全部 HTTP 入口路由，不查库。
     * 图为空时返回空列表。
     */
    public static List<OpenHttpRoute> parseRoutes(Long testProjectId, Long testFlowId, GraphJson graph) {
        List<OpenHttpRoute> list = new ArrayList<>();
        if (graph == null || graph.getNodes() == null) {
            return list;
        }
        for (GraphNode node : graph.getNodes()) {
            OpenHttpRoute route = toRoute(testProjectId, testFlowId, graph, node);
            if (route != null) {
                list.add(route);
            }
        }
        return list;
    }
}
