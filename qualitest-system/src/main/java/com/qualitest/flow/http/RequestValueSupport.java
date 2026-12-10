package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.qualitest.project.domain.TestProjectApi;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HTTP 请求测值的读写与合并工具。
 * <p>
 * 测值按四个部位存放：请求头 {@code headers}、查询 {@code query}、路径 {@code path}、正文 {@code body}。
 * 接口资产写在 {@code request_value} 列；流程图 HTTP 节点写在 {@code data.requestValue}。
 * 调试台使用接口测值；跑流只读节点测值。
 * {@code body.mode} 决定是否发出正文；叠测值时不修改 mode。
 */
public final class RequestValueSupport {

    /** 请求头测值桶：header 名 → 值 */
    public static final String KEY_HEADERS = "headers";
    /** Cookie 测值桶 */
    public static final String KEY_COOKIES = "cookies";
    /** 鉴权测值桶（运行时读取后续批次） */
    public static final String KEY_AUTH = "auth";
    /** Query 测值桶：参数名 → 值 */
    public static final String KEY_QUERY = "query";
    /** Path 测值桶：路径变量名 → 值 */
    public static final String KEY_PATH = "path";
    /** 正文测值桶：JSON 对象/字符串，或 form/urlencoded 的字段名→值 */
    public static final String KEY_BODY = "body";
    /** 节点 data 上存放整份测值的字段名 */
    public static final String NODE_KEY = "requestValue";

    private static final Set<String> BUCKET_KEYS = Set.of(
            KEY_HEADERS, KEY_COOKIES, KEY_AUTH, KEY_QUERY, KEY_PATH, KEY_BODY);

    private RequestValueSupport() {
    }

    /** 四桶是否皆空（无有效测值）。 */
    public static boolean isEmpty(JSONObject rv) {
        if (rv == null || rv.isEmpty()) {
            return true;
        }
        for (String key : BUCKET_KEYS) {
            if (bucketNonEmpty(rv.get(key))) {
                return false;
            }
        }
        return true;
    }

    /** 只拷贝非空四桶；入参空则返回空对象。 */
    public static JSONObject copyBuckets(JSONObject rv) {
        JSONObject out = new JSONObject();
        if (rv == null) {
            return out;
        }
        for (String key : BUCKET_KEYS) {
            Object v = rv.get(key);
            if (bucketNonEmpty(v)) {
                out.put(key, copyValue(v));
            }
        }
        return out;
    }

    /** 从接口资产 request_value 列解析测值桶；解析失败返回空对象。 */
    public static JSONObject fromApiRequestValue(TestProjectApi api) {
        if (api == null || api.getRequestValue() == null || api.getRequestValue().isBlank()) {
            return new JSONObject();
        }
        try {
            JSONObject root = JSON.parseObject(api.getRequestValue());
            if (root == null) {
                return new JSONObject();
            }
            return fromRequestObject(root, api.getRequestConfig());
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 从测值对象取四桶；无请求结构时顶层杂项归入 body。 */
    public static JSONObject fromRequestObject(JSONObject requestObj) {
        return fromRequestObject(requestObj, null);
    }

    /**
     * 从测值对象取四桶。
     * 已在四桶内的字段原样保留；写在根上的杂项按请求结构参数名抬进 headers/query/path，
     * 结构认不出的抬进 body。
     *
     * @param requestConfigJson 请求结构 JSON，用于按参数名判断杂项该进哪一桶；可空
     */
    public static JSONObject fromRequestObject(JSONObject requestObj, String requestConfigJson) {
        if (requestObj == null || requestObj.isEmpty()) {
            return new JSONObject();
        }
        JSONObject out = copyBuckets(requestObj);
        // 根上杂项：按结构参数名抬进对应桶
        ParamNameIndex idx = indexParamNames(requestConfigJson);
        JSONObject headers = ensureMap(out, KEY_HEADERS);
        JSONObject cookies = ensureMap(out, KEY_COOKIES);
        JSONObject query = ensureMap(out, KEY_QUERY);
        JSONObject path = ensureMap(out, KEY_PATH);
        JSONObject bodyFields = new JSONObject();
        for (String key : List.copyOf(requestObj.keySet())) {
            if (BUCKET_KEYS.contains(key)) {
                continue;
            }
            placeByName(key, requestObj.get(key), idx, headers, cookies, query, path, bodyFields);
        }
        if (!headers.isEmpty()) {
            out.put(KEY_HEADERS, headers);
        } else {
            out.remove(KEY_HEADERS);
        }
        if (!cookies.isEmpty()) {
            out.put(KEY_COOKIES, cookies);
        } else {
            out.remove(KEY_COOKIES);
        }
        if (!query.isEmpty()) {
            out.put(KEY_QUERY, query);
        } else {
            out.remove(KEY_QUERY);
        }
        if (!path.isEmpty()) {
            out.put(KEY_PATH, path);
        } else {
            out.remove(KEY_PATH);
        }
        if (!bodyFields.isEmpty()) {
            Object body = out.get(KEY_BODY);
            if (body instanceof Map<?, ?> map) {
                JSONObject bodyObj = body instanceof JSONObject jo ? new JSONObject(jo) : new JSONObject(map);
                bodyObj.putAll(bodyFields);
                out.put(KEY_BODY, bodyObj);
            } else if (body == null) {
                out.put(KEY_BODY, bodyFields);
            }
        }
        return out;
    }

    /**
     * 从节点 data.requestValue 解析四桶。
     * 未写该字段返回空对象；有结构时用 api.requestConfig 抬顶层杂项。
     */
    public static JSONObject fromNodeData(Object nodeData, TestProjectApi api) {
        Object rawRv = getNodeField(nodeData, NODE_KEY);
        if (rawRv == null) {
            return new JSONObject();
        }
        JSONObject rv = toJsonObject(rawRv);
        if (rv == null || rv.isEmpty()) {
            return new JSONObject();
        }
        String rc = api != null ? api.getRequestConfig() : null;
        return fromRequestObject(rv, rc);
    }

    /**
     * 合并两份测值：以 base 为底。
     * headers/query/path 按键名覆盖；body 只要 overlay 带了就整段替换（不做字段级深合并）。
     */
    public static JSONObject mergeRequestValues(JSONObject base, JSONObject overlay) {
        JSONObject out = copyBuckets(base);
        if (overlay == null || overlay.isEmpty()) {
            return out;
        }
        mergeMapBucket(out, KEY_HEADERS, overlay.getJSONObject(KEY_HEADERS));
        mergeMapBucket(out, KEY_COOKIES, overlay.getJSONObject(KEY_COOKIES));
        mergeMapBucket(out, KEY_AUTH, overlay.getJSONObject(KEY_AUTH));
        mergeMapBucket(out, KEY_QUERY, overlay.getJSONObject(KEY_QUERY));
        mergeMapBucket(out, KEY_PATH, overlay.getJSONObject(KEY_PATH));
        if (overlay.containsKey(KEY_BODY) && overlay.get(KEY_BODY) != null) {
            out.put(KEY_BODY, copyValue(overlay.get(KEY_BODY)));
        }
        return out;
    }

    /** 整理为落盘 Map：只含非空四桶；四桶皆空返回 null（表示节点不写测值字段）。 */
    public static Map<String, Object> toPersistMap(JSONObject rv) {
        JSONObject copy = copyBuckets(rv);
        if (isEmpty(copy)) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (String key : BUCKET_KEYS) {
            if (copy.containsKey(key)) {
                map.put(key, copy.get(key));
            }
        }
        return map;
    }

    /** 从请求结构收集全部参数名（声明头 + query + path + 表单字段）。 */
    public static Set<String> collectParamNames(String requestConfigJson) {
        return indexParamNames(requestConfigJson).all();
    }

    /** 按部位收集结构中的参数名，供杂项抬桶与孤儿测值检查使用。 */
    public static ParamNameIndex indexParamNames(String requestConfigJson) {
        ParamNameIndex idx = new ParamNameIndex();
        if (requestConfigJson == null || requestConfigJson.isBlank()) {
            return idx;
        }
        try {
            JSONObject root = JSON.parseObject(requestConfigJson);
            if (root == null) {
                return idx;
            }
            collectNames(root.getJSONArray("headerParams"), idx.headers);
            collectNames(root.getJSONArray("cookieParams"), idx.cookies);
            collectNames(root.getJSONArray("queryParams"), idx.query);
            collectNames(root.getJSONArray("pathParams"), idx.path);
            JSONObject body = root.getJSONObject("body");
            if (body != null) {
                collectNames(body.getJSONArray("formData"), idx.bodyFields);
                collectNames(body.getJSONArray("urlencoded"), idx.bodyFields);
            }
        } catch (Exception ignored) {
            // 结构解析失败时杂项统一进 body
        }
        return idx;
    }

    /** 按结构参数名把单个杂项字段放入对应桶；结构未声明则进 body。 */
    private static void placeByName(
            String name,
            Object val,
            ParamNameIndex idx,
            JSONObject headers,
            JSONObject cookies,
            JSONObject query,
            JSONObject path,
            JSONObject bodyFields) {
        if (name == null || name.isBlank()) {
            return;
        }
        String n = name.trim();
        if (idx.headers.contains(n)) {
            headers.put(n, val);
        } else if (idx.cookies.contains(n)) {
            cookies.put(n, val);
        } else if (idx.query.contains(n)) {
            query.put(n, val);
        } else if (idx.path.contains(n)) {
            path.put(n, val);
        } else {
            bodyFields.put(n, val);
        }
    }

    /** 取出指定桶的可变副本；没有则新建空对象。 */
    private static JSONObject ensureMap(JSONObject out, String key) {
        JSONObject m = out.getJSONObject(key);
        if (m == null) {
            m = new JSONObject();
        } else {
            m = new JSONObject(m);
        }
        return m;
    }

    /** 把 overlay 中的键值合并进 out 的同名 Map 桶。 */
    private static void mergeMapBucket(JSONObject out, String key, JSONObject overlay) {
        if (overlay == null || overlay.isEmpty()) {
            return;
        }
        JSONObject base = out.getJSONObject(key);
        if (base == null) {
            base = new JSONObject();
            out.put(key, base);
        }
        base.putAll(overlay);
    }

    /** 判断桶内容是否有有效值（空 Map/空串/空集合视为空）。 */
    private static boolean bucketNonEmpty(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Map<?, ?> m) {
            return !m.isEmpty();
        }
        if (v instanceof String s) {
            return !s.isBlank();
        }
        if (v instanceof Collection<?> c) {
            return !c.isEmpty();
        }
        return true;
    }

    /** 深拷贝桶值（对象/数组拷贝；标量原样返回）。 */
    private static Object copyValue(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof JSONObject jo) {
            return new JSONObject(jo);
        }
        if (v instanceof Map<?, ?> map) {
            return new JSONObject(map);
        }
        if (v instanceof List<?> || v instanceof JSONArray) {
            return JSON.parse(JSON.toJSONString(v));
        }
        return v;
    }

    /** 从参数行数组收集非空 name。 */
    private static void collectNames(JSONArray arr, Set<String> names) {
        if (arr == null || arr.isEmpty()) {
            return;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject row = arr.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String name = row.getString("name");
            if (name != null && !name.isBlank()) {
                names.add(name.trim());
            }
        }
    }

    /** 从 Map 或 JSONObject 形态的节点 data 取字段。 */
    private static Object getNodeField(Object nodeData, String key) {
        if (nodeData instanceof JSONObject obj) {
            return obj.get(key);
        }
        if (nodeData instanceof Map<?, ?> map) {
            return map.get(key);
        }
        return null;
    }

    /** 把 Map / JSON 字符串 / JsonNode 等常见形态转成 JSONObject。 */
    private static JSONObject toJsonObject(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof JSONObject obj) {
            return obj;
        }
        if (raw instanceof Map<?, ?> map) {
            return new JSONObject(map);
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return JSON.parseObject(text);
            } catch (Exception e) {
                return null;
            }
        }
        if (raw instanceof JsonNode jn && jn.isObject()) {
            return JSON.parseObject(jn.toString());
        }
        return null;
    }

    /** 请求结构里各部位已声明的参数名集合。 */
    public static final class ParamNameIndex {
        /** 声明头名 */
        final Set<String> headers = new LinkedHashSet<>();
        /** cookie 名 */
        final Set<String> cookies = new LinkedHashSet<>();
        /** query 参数名 */
        final Set<String> query = new LinkedHashSet<>();
        /** path 变量名 */
        final Set<String> path = new LinkedHashSet<>();
        /** formData / urlencoded 字段名 */
        final Set<String> bodyFields = new LinkedHashSet<>();

        /** 四部位参数名并集 */
        public Set<String> all() {
            Set<String> all = new LinkedHashSet<>();
            all.addAll(headers);
            all.addAll(cookies);
            all.addAll(query);
            all.addAll(path);
            all.addAll(bodyFields);
            return all;
        }
    }
}
