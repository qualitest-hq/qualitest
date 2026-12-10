package com.qualitest.ai.tools.flow;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.ai.tools.FlowDesignIds;
import com.qualitest.ai.tools.FlowDesignToolContext;
import com.qualitest.ai.tools.FlowDesignToolNames;
import com.qualitest.ai.tools.QualitestTool;
import com.qualitest.ai.tools.ToolResultByteFit;
import com.qualitest.flow.diagnose.HttpNodeApiHealthChecker;
import com.qualitest.flow.diagnose.HttpNodeApiHealthWarning;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.model.GraphNodeShellSupport;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.mapper.TestProjectApiMapper;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * 检查画布上「项目接口」HTTP 节点的 API 语义健康。
 * <p>
 * 解析当前画布（优先草稿 graphJson，否则按 testFlowId 加载），检查绑定接口是否仍在、
 * 测值参数是否孤儿、抽取路径是否还能对上响应结构。不写库。
 * 返回 healthy、warningCount、warningCodes、warnings（可带绑定接口名/路径及节点残留 path/method）。
 * 返回前按体检结果形状做字节上限裁剪。
 */
public class GetFlowApiHealthTool implements QualitestTool {

    private final FlowGraphContextResolver graphResolver;
    private final HttpNodeApiHealthChecker healthChecker;
    private final TestProjectApiMapper testProjectApiMapper;

    public GetFlowApiHealthTool(FlowGraphContextResolver graphResolver,
                                HttpNodeApiHealthChecker healthChecker,
                                TestProjectApiMapper testProjectApiMapper) {
        this.graphResolver = graphResolver;
        this.healthChecker = healthChecker;
        this.testProjectApiMapper = testProjectApiMapper;
    }

    @Override
    public String getName() {
        return FlowDesignToolNames.GET_FLOW_API_HEALTH.getId();
    }

    @Override
    public String execute(Map<String, Object> arguments, FlowDesignToolContext ctx) {
        // 解析要体检的画布图
        FlowGraphContextResolver.ResolvedGraph resolved = graphResolver.resolve(arguments, ctx);
        if (!resolved.isOk()) {
            return resolved.errorJson();
        }
        GraphJson graph = resolved.graph();

        // 按 API id 缓存加载结果，同一接口只查一次库
        Map<Long, TestProjectApi> apiCache = new HashMap<>();
        List<HttpNodeApiHealthWarning> warnings = healthChecker.checkGraph(
                graph.toJsonString(),
                id -> apiCache.computeIfAbsent(id, this::loadActiveApi));

        Map<String, Map<String, Object>> nodeHints = collectHttpNodeHints(graph, apiCache);
        JSONArray warningArr = new JSONArray();
        TreeSet<String> codes = new TreeSet<>();
        for (HttpNodeApiHealthWarning w : warnings) {
            if (w == null) {
                continue;
            }
            if (w.code != null && !w.code.isBlank()) {
                codes.add(w.code);
            }
            JSONObject item = new JSONObject();
            item.put("code", w.code);
            item.put("nodeId", w.nodeId);
            item.put("nodeName", w.nodeName);
            if (w.testProjectApiId != null) {
                item.put("testProjectApiId", String.valueOf(w.testProjectApiId));
            }
            item.put("message", w.message);
            if (w.detail != null && !w.detail.isBlank()) {
                item.put("detail", w.detail);
            }
            Map<String, Object> hint = w.nodeId != null ? nodeHints.get(w.nodeId) : null;
            if (hint != null) {
                putIfPresent(item, "apiName", hint.get("apiName"));
                putIfPresent(item, "apiPath", hint.get("apiPath"));
                putIfPresent(item, "httpMethod", hint.get("httpMethod"));
            }
            warningArr.add(item);
        }

        JSONObject result = new JSONObject();
        if (ctx.getTestFlowId() != null) {
            result.put("testFlowId", String.valueOf(ctx.getTestFlowId()));
        }
        result.put("healthy", warnings.isEmpty());
        result.put("warningCount", warnings.size());
        result.put("warningCodes", codes);
        result.put("warnings", warningArr);
        if (warnings.isEmpty()) {
            result.put("message", "当前画布无 API 语义告警");
        } else {
            result.put("hint", "API_MISSING 时用 search_apis 按 apiName/apiPath 找现行接口，"
                    + "再 submit_http_node（op=update）换绑 testProjectApiId；"
                    + "ORPHAN_PARAM / EXTRACT_PATH_MISSING 时对照 get_api_details 调整测值或抽取");
        }
        return ToolResultByteFit.fitApiHealth(result, ctx.getMaxToolResultBytes());
    }

    /**
     * 按 id 加载未删除的项目 API；查无或已删除返回 null（体检侧记为 API_MISSING）。
     */
    private TestProjectApi loadActiveApi(Long id) {
        if (id == null) {
            return null;
        }
        TestProjectApi api = testProjectApiMapper.selectTestProjectApiById(id);
        if (api == null || (api.getDelStatus() != null && api.getDelStatus() != 0)) {
            return null;
        }
        return api;
    }

    /**
     * 遍历图中 HTTP 节点，拼出换绑提示：优先按 testProjectApiId 查库取接口名与路径；
     * 接口缺失时用节点展示名，并带上 data 里可能残留的 apiPath / httpMethod。
     */
    private Map<String, Map<String, Object>> collectHttpNodeHints(
            GraphJson graph, Map<Long, TestProjectApi> apiCache) {
        Map<String, Map<String, Object>> hints = new LinkedHashMap<>();
        if (graph == null || graph.getNodes() == null) {
            return hints;
        }
        for (GraphNode node : graph.getNodes()) {
            if (node == null || node.getId() == null || node.getData() == null) {
                continue;
            }
            String type = node.getType();
            if (type != null && !type.isBlank() && !"http".equals(type)) {
                continue;
            }
            Map<String, Object> data = node.getData();
            Map<String, Object> hint = new LinkedHashMap<>();
            Long apiId = FlowDesignIds.parseLong(data.get("testProjectApiId"));
            TestProjectApi api = apiId != null
                    ? apiCache.computeIfAbsent(apiId, this::loadActiveApi)
                    : null;
            if (api != null) {
                putIfPresent(hint, "apiName", api.getApiName());
                putIfPresent(hint, "apiPath", api.getApiPath());
                putIfPresent(hint, "httpMethod", httpMethodFromRequestConfig(api.getRequestConfig()));
            } else {
                putIfPresent(hint, "apiPath", data.get("apiPath"));
                putIfPresent(hint, "httpMethod", data.get("httpMethod"));
                String display = GraphNodeShellSupport.displayName(node);
                if (display != null && !display.isBlank()) {
                    hint.put("apiName", display);
                }
            }
            if (!hint.isEmpty()) {
                hints.put(node.getId(), hint);
            }
        }
        return hints;
    }

    private static String httpMethodFromRequestConfig(String requestConfigJson) {
        if (requestConfigJson == null || requestConfigJson.isBlank()) {
            return null;
        }
        try {
            JSONObject rc = JSON.parseObject(requestConfigJson);
            if (rc == null) {
                return null;
            }
            String method = rc.getString("method");
            return method != null && !method.isBlank() ? method.trim().toUpperCase() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 非空字符串才写入 JSON 字段 */
    private static void putIfPresent(JSONObject item, String key, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value);
        if (!text.isBlank() && !"null".equals(text)) {
            item.put(key, text);
        }
    }

    private static void putIfPresent(Map<String, Object> hint, String key, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value);
        if (!text.isBlank() && !"null".equals(text)) {
            hint.put(key, text);
        }
    }
}