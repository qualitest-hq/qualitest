package com.qualitest.project.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.flow.validate.GraphJsonValidator;
import com.qualitest.flow.validate.GraphValidationResult;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.DerivedCredential;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.PrefabParam;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.TemplateAuthProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PrefabricatedTemplateExtrasSupport：凭证派生、画布绑接口、flow/asset/env 合并、模板 authProfiles 解析。
 * 覆盖：流 extracts 派生、非完整路径 extracts 不派生、credential 快捷写法派生、setCookie→Cookie、无来源返回 null、
 * authProfiles 可多条、内置登录流 HTTP 节点与正式节点同形。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PrefabricatedTemplateExtrasSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PrefabricatedTemplateExtrasSupportTest {

    /**
     * 有登录抽取的预制测试流 → Bearer 托管头。
     */
    @Test
    @Order(1)
    @DisplayName("flows extracts 派生 Bearer 与 asset 头")
    void derive_fromFlows_bearer() {
        // 前提：内置登录流含 body extract → asset.adminAuth.token
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "管理端登录", "POST", "/login", "adminAuth", "token", "body", "$.token");

        DerivedCredential derived = PrefabricatedTemplateExtrasSupport.deriveCredential(flows);

        // 期望：Bearer 托管头指向 asset
        assertNotNull(derived);
        assertEquals("Authorization", derived.getHeaderName());
        assertEquals("Bearer {{asset.adminAuth.token}}", derived.getHeaderValueTemplate());
    }

    /**
     * 前提：extracts name 不是 asset.… / flow.… 完整路径。
     * 期望：无法派生凭证。
     */
    @Test
    @Order(2)
    @DisplayName("非完整路径 extracts 不派生")
    void derive_fromFlows_incompleteExtractName_ignored() {
        String flows = """
                [{"flowName":"客户端登录","graphJson":{"nodes":[{
                  "id":"login_http","type":"http","data":{
                    "extracts":[{"from":"body","expr":"$.data.token","name":"token"}]
                  }
                }],"edges":[]}}]
                """;

        assertNull(PrefabricatedTemplateExtrasSupport.deriveCredential(flows));
    }

    /** setCookie 抽取 → Cookie 托管头。 */
    @Test
    @Order(3)
    @DisplayName("setCookie 派生 Cookie 头")
    void derive_fromFlows_session() {
        // 前提：setCookie extract → asset.adminAuth.jsessionId
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "Session 登录", "POST", "/login", "adminAuth", "jsessionId", "setCookie", "JSESSIONID");

        DerivedCredential derived = PrefabricatedTemplateExtrasSupport.deriveCredential(flows);

        // 期望：Cookie 托管头
        assertNotNull(derived);
        assertEquals("Cookie", derived.getHeaderName());
        assertEquals("JSESSIONID={{asset.adminAuth.jsessionId}}", derived.getHeaderValueTemplate());
    }

    /**
     * 前提：素材条目缺少 key。
     * 期望：跳过该行，返回空列表。
     */
    @Test
    @Order(4)
    @DisplayName("素材缺 key 跳过")
    void parseParams_skipsRowsWithoutKey() {
        String raw = "[{\"value\":{\"username\":\"admin\"}}]";
        assertTrue(PrefabricatedTemplateExtrasSupport.parseParams(raw).isEmpty());
    }

    /**
     * 前提：素材条目为 {key, value, remark}。
     * 期望：解析为 asset 参数，name 取 key，值与备注原样保留。
     */
    @Test
    @Order(4)
    @DisplayName("素材按 key 解析")
    void parseParams_readsKey() {
        List<PrefabParam> params = PrefabricatedTemplateExtrasSupport.parseParams(
                "[{\"key\":\"adminAuth\",\"value\":{\"username\":\"admin\"},\"remark\":\"管理端口令\"}]");

        assertEquals(1, params.size());
        assertEquals("asset", params.get(0).getKind());
        assertEquals("adminAuth", params.get(0).getName());
        assertEquals("管理端口令", params.get(0).getRemark());
    }

    /** 没有任何凭证来源时返回 null。 */
    @Test
    @Order(4)
    @DisplayName("无凭证来源返回 null")
    void derive_empty() {
        assertNull(PrefabricatedTemplateExtrasSupport.deriveCredential("[]"));
    }

    /**
     * 前提：credential 快捷写法为 clientAuth + header=token + extract=$.data。
     * 期望：托管头 token + {{asset.clientAuth.data}}，不落到 adminAuth Bearer。
     */
    @Test
    @Order(5)
    @DisplayName("credential 快捷写法派生客户端 header token")
    void derive_fromShortcut_clientHeader() {
        JSONObject credential = JSON.parseObject("{\"asset\":\"clientAuth\",\"extract\":\"$.data\","
                + "\"headerName\":\"token\",\"headerValueTemplate\":\"{{token}}\"}");

        DerivedCredential derived = PrefabricatedTemplateExtrasSupport.deriveCredentialFromShortcut(credential);

        assertNotNull(derived);
        assertEquals("token", derived.getHeaderName());
        assertEquals("{{asset.clientAuth.data}}", derived.getHeaderValueTemplate());
    }

    /**
     * 前提：credential 快捷写法为 adminAuth + header=token。
     * 期望：{{asset.adminAuth.data}}。
     */
    @Test
    @Order(6)
    @DisplayName("credential 快捷写法派生管理端 header token")
    void derive_fromShortcut_adminHeader() {
        JSONObject credential = JSON.parseObject("{\"asset\":\"adminAuth\",\"extract\":\"$.data\","
                + "\"headerName\":\"token\",\"headerValueTemplate\":\"{{token}}\"}");

        DerivedCredential derived = PrefabricatedTemplateExtrasSupport.deriveCredentialFromShortcut(credential);

        assertNotNull(derived);
        assertEquals("token", derived.getHeaderName());
        assertEquals("{{asset.adminAuth.data}}", derived.getHeaderValueTemplate());
    }

    /**
     * 前提：authProfiles 单条，含 match / 完整头 / 响应约定 / credential。
     * 期望：各字段原样解析；完整头判定为 true。
     */
    @Test
    @Order(6)
    @DisplayName("parseTemplateAuthProfiles 解析单条")
    void parseTemplateAuthProfiles_single() {
        var list = PrefabricatedTemplateExtrasSupport.parseTemplateAuthProfiles(
                "[{\"name\":\"客户端\",\"match\":{\"pathPrefix\":[\"/api/\"]},\"headerName\":\"Authorization\","
                        + "\"headerValueTemplate\":\"Bearer {{asset.clientAuth.token}}\","
                        + "\"responseConvention\":{\"codePath\":\"code\",\"successValues\":[0]},"
                        + "\"credential\":{\"asset\":\"clientAuth\"}}]",
                "客户端");

        assertEquals(1, list.size());
        TemplateAuthProfile profile = list.get(0);
        assertEquals(List.of("/api/"), profile.getMatch().getPathPrefix());
        assertTrue(profile.hasCompleteHeader());
        assertEquals("code", profile.getResponseConvention().get("codePath"));
        assertEquals("clientAuth", profile.getCredential().getString("asset"));
    }

    /**
     * 前提：authProfiles 为空串 / 空数组 / 2 条。
     * 期望：空串与空数组返回空列表；2 条合法且带 name。
     */
    @Test
    @Order(7)
    @DisplayName("parseTemplateAuthProfiles 空值放行、多条合法")
    void parseTemplateAuthProfiles_emptyAndMulti() {
        assertTrue(PrefabricatedTemplateExtrasSupport.parseTemplateAuthProfiles("", "t").isEmpty());
        assertTrue(PrefabricatedTemplateExtrasSupport.parseTemplateAuthProfiles("[]", "t").isEmpty());
        var list = PrefabricatedTemplateExtrasSupport.parseTemplateAuthProfiles(
                "[{\"name\":\"管理端 Bearer\"},{\"name\":\"客户端 Bearer\"}]", "t");
        assertEquals(2, list.size());
        assertEquals("管理端 Bearer", list.get(0).getName());
        assertEquals("客户端 Bearer", list.get(1).getName());
    }

    @Test
    @Order(7)
    @DisplayName("resolveTemplateProfileName 单端回落、多端缺 name 抛")
    void resolveTemplateProfileName_singleFallback_multiRequiresName() {
        assertEquals("商城双端", PrefabricatedTemplateExtrasSupport.resolveTemplateProfileName(null, "商城双端", 1));
        assertEquals("管理端 Bearer", PrefabricatedTemplateExtrasSupport.resolveTemplateProfileName(
                "管理端 Bearer", "商城双端", 2));
        ServiceException ex = assertThrows(ServiceException.class,
                () -> PrefabricatedTemplateExtrasSupport.resolveTemplateProfileName(null, "商城双端", 2));
        assertTrue(ex.getMessage().contains("须填写 name"));
    }

    /** 合成 id 优先 remap，不再依赖 path（薄节点可无 apiPath）。 */
    @Test
    @Order(7)
    @DisplayName("bindGraphApis 合成 id remap")
    void bindGraphApis_synthRemap() {
        // 前提：节点仅有合成 id，无 path
        String graph = """
                {"nodes":[{"id":"login_http","type":"http","data":{
                  "httpMethod":"POST","testProjectApiId":"tpl_ab_login"
                }},{"id":"probe_http","type":"http","data":{
                  "httpMethod":"GET","testProjectApiId":"tpl_ab_getInfo"
                }}],"edges":[],"meta":{}}
                """;
        Map<String, Long> synth = Map.of("tpl_ab_login", 101L, "tpl_ab_getInfo", 102L);

        String bound = PrefabricatedTemplateExtrasSupport.bindGraphApis(graph, synth);

        assertTrue(bound.contains("\"testProjectApiId\":\"101\""));
        assertTrue(bound.contains("\"testProjectApiId\":\"102\""));
        assertFalse(bound.contains("tpl_ab_login"));
    }

    /**
     * 前提：节点挂作者期雪花数字 id，map 指向项目主键。
     * 期望：优先 remap，不被「纯数字=项目主键」短路。
     */
    @Test
    @Order(6)
    @DisplayName("bindGraphApis 数字作者期 id 也 remap")
    void bindGraphApis_numericAuthoringIdRemap() {
        String graph = """
                {"nodes":[{"id":"login_http","type":"http","data":{
                  "httpMethod":"POST","testProjectApiId":"2100000000000004101"
                }}],"edges":[],"meta":{}}
                """;
        Map<String, Long> synth = Map.of("2100000000000004101", 501L);

        String bound = PrefabricatedTemplateExtrasSupport.bindGraphApis(graph, synth);

        assertTrue(bound.contains("\"testProjectApiId\":\"501\""));
        assertFalse(bound.contains("2100000000000004101"));
    }

    /** 已是数字项目 id 且不在 remap 表时跳过。 */
    @Test
    @Order(7)
    @DisplayName("bindGraphApis 数字项目 id 跳过")
    void bindGraphApis_numericProjectIdSkipped() {
        // 前提：无合成 id、仅有数字项目主键
        String graph = """
                {"nodes":[
                  {"id":"a","type":"http","data":{"httpMethod":"POST","apiPath":"/login"}},
                  {"id":"b","type":"http","data":{"httpMethod":"GET","testProjectApiId":"55"}}
                ],"edges":[],"meta":{}}
                """;

        String bound = PrefabricatedTemplateExtrasSupport.bindGraphApis(graph, Map.of());

        // 期望：无 id 的节点不绑定；已有数字 id 保持不变
        assertFalse(bound.contains("\"testProjectApiId\":\"77\""));
        assertTrue(bound.contains("\"testProjectApiId\":\"55\""));
    }

    /** 内置登录图可写入合成 id。 */
    @Test
    @Order(9)
    @DisplayName("builtinLoginFlowJson 写入合成 apiId")
    void builtinLoginFlow_writesSynthIds() {
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "管理端登录", "POST", "/login", "adminAuth", "token", "body", "$.token",
                "GET", "/getInfo", "tpl_ab_login", "tpl_ab_getInfo", "登录", "获取用户信息");
        String graph = PrefabricatedTemplateExtrasSupport.parseFlows(flows).get(0).getGraphJson();

        assertTrue(graph.contains("tpl_ab_login"));
        assertTrue(graph.contains("tpl_ab_getInfo"));
        assertFalse(graph.contains("\"apiName\""));
    }

    /** 探活再登录图含 Condition + 探活 whitelist。 */
    @Test
    @Order(9)
    @DisplayName("builtinLoginFlowJson 含探活分支")
    void builtinLoginFlow_hasProbeBranches() {
        // 前提：默认探活 /getInfo
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "管理端登录", "POST", "/login", "adminAuth", "token", "body", "$.token");
        String graph = PrefabricatedTemplateExtrasSupport.parseFlows(flows).get(0).getGraphJson();

        // 期望：场景入口连出、schemaVersion=2、探活 whitelist、登录 extract 与口令占位符
        assertTrue(graph.contains("scenario-entry"));
        assertTrue(graph.contains("e_entry"));
        assertTrue(graph.contains("\"schemaVersion\":2") || graph.contains("\"schemaVersion\": 2"));
        assertFalse(graph.contains("startNodeId"));
        assertTrue(graph.contains("cond_token"));
        assertTrue(graph.contains("probe_http"));
        assertTrue(graph.contains("cond_alive"));
        assertTrue(graph.contains("login_http"));
        assertTrue(graph.contains("whitelist"));
        assertTrue(graph.contains("http.expectedMatch"));
        assertTrue(graph.contains("401"));
        assertTrue(graph.contains("403"));
        assertTrue(graph.contains("asset.adminAuth.token"));
        assertTrue(graph.contains("{{asset.adminAuth.username}}"));
        assertFalse(graph.contains("\"apiPath\""));
        assertFalse(graph.contains("\"httpMethod\""));
    }

    /**
     * 前提：内置登录流（绑预制登录/探活口）。
     * 期望：登录、探活 HTTP 节点 data 与正式 http 节点同形：完整 requestValue（登录 auth=none、探活 inherit）、
     * successCheck.status + bizCode、空串脚本、extractsOnFailure、retryUntil；登录 body 在 requestValue 里，探活无 body。
     */
    @Test
    @Order(9)
    @DisplayName("builtinLoginFlowJson HTTP 节点为正式节点形态")
    void builtinLoginFlow_httpNodesHaveFormalShape() {
        JSONObject graph = builtinLoginGraph();
        JSONObject login = nodeById(graph, "login_http").getJSONObject("data");
        JSONObject probe = nodeById(graph, "probe_http").getJSONObject("data");

        assertEquals("9001", login.getString("testProjectApiId"));
        assertEquals("none", login.getJSONObject("requestValue").getJSONObject("auth").getString("mode"));
        assertEquals("{{asset.adminAuth.username}}",
                login.getJSONObject("requestValue").getJSONObject("body").getString("username"));
        assertTrue(login.getJSONObject("requestValue").containsKey("headers"));
        assertEquals("2xx", login.getJSONObject("successCheck").getJSONObject("status").getString("mode"));
        assertEquals("inherit", login.getJSONObject("successCheck").getJSONObject("bizCode").getString("mode"));
        assertEquals("", login.getString("preRequestScript"));
        assertEquals("", login.getString("postRequestScript"));
        assertEquals("skip", login.getString("extractsOnFailure"));
        assertEquals(1, login.getJSONObject("retryUntil").getIntValue("maxAttempts"));
        assertEquals(1, login.getJSONArray("extracts").size());

        assertEquals("9002", probe.getString("testProjectApiId"));
        assertEquals("inherit", probe.getJSONObject("requestValue").getJSONObject("auth").getString("mode"));
        assertFalse(probe.getJSONObject("requestValue").containsKey("body"));
        assertEquals("whitelist", probe.getJSONObject("successCheck").getJSONObject("status").getString("mode"));
        assertEquals("off", probe.getJSONObject("successCheck").getJSONObject("bizCode").getString("mode"));
        assertEquals("skip", probe.getString("extractsOnFailure"));
        assertNotNull(probe.getJSONObject("retryUntil"));
    }

    /** 客户端登录图 body 绑 mobile/password 素材。 */
    @Test
    @Order(10)
    @DisplayName("builtinLoginFlowJson 客户端绑 mobile 口令")
    void builtinLoginFlow_clientAuthBody() {
        // 前提：entryKey=clientAuth
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "客户端登录", "POST", "/api/account/auth/login", "clientAuth", "token", "body", "$.data.token",
                "GET", "/api/account/auth/profile");
        String graph = PrefabricatedTemplateExtrasSupport.parseFlows(flows).get(0).getGraphJson();

        // 期望：登录 body 引用 clientAuth 口令，不用 username
        assertTrue(graph.contains("{{asset.clientAuth.mobile}}"));
        assertTrue(graph.contains("{{asset.clientAuth.password}}"));
        assertFalse(graph.contains("username"));
    }

    /** asset 合并进素材库。 */
    @Test
    @Order(7)
    @DisplayName("mergeAssetVariables")
    void mergeAsset() {
        // 前提：空素材库 + asset 参数（对象值）
        List<PrefabParam> params = PrefabricatedTemplateExtrasSupport.parseParams(
                "[{\"key\":\"clientAuth\","
                        + "\"value\":{\"mobile\":\"13800000001\",\"password\":\"Test@123456\"}}]");

        String next = PrefabricatedTemplateExtrasSupport.mergeAssetVariables("[]", params);

        // 期望：写入 clientAuth 包装
        assertTrue(next.contains("clientAuth"));
        assertTrue(next.contains("13800000001"));
    }

    /** env 合并同 key 不覆盖。 */
    @Test
    @Order(8)
    @DisplayName("mergeEnvVariables 同名不覆盖")
    void mergeEnv() {
        // 前提：已有 timeout；模板再给 timeout 与新键（来自 envVariables）
        String existing = "[{\"id\":1,\"key\":\"timeout\",\"value\":1000}]";
        List<PrefabParam> params = PrefabricatedTemplateExtrasSupport.paramsFromEnvVariablesJson(
                "[{\"key\":\"timeout\",\"value\":\"9999\"},"
                        + "{\"key\":\"region\",\"value\":\"cn\"}]");

        String next = PrefabricatedTemplateExtrasSupport.mergeEnvVariables(existing, params);

        // 期望：timeout 仍 1000；新增 region
        assertTrue(next.contains("\"timeout\":1000") || next.contains("\"timeout\": 1000")
                || next.contains("\"value\":1000"));
        assertTrue(next.contains("region"));
        assertFalse(next.contains("9999"));
    }

    @Test
    @Order(9)
    @DisplayName("parseEnvs 读名称/URL/变量；空条目跳过")
    void parseEnvs() {
        List<PrefabricatedTemplateExtrasSupport.PrefabEnv> envs = PrefabricatedTemplateExtrasSupport.parseEnvs(
                "[{\"envName\":\"默认环境\",\"envUrl\":\"http://localhost:8801\",\"envVariables\":[]},"
                        + "{\"envName\":\"\",\"envUrl\":\"\",\"envVariables\":[]}]");
        assertEquals(1, envs.size());
        assertEquals("默认环境", envs.get(0).getEnvName());
        assertEquals("http://localhost:8801", envs.get(0).getEnvUrl());
        assertEquals("[]", envs.get(0).getEnvVariablesJson());
    }

    @Test
    @Order(10)
    @DisplayName("isPlaceholderEnvUrl 认空串与 127.0.0.1")
    void isPlaceholderEnvUrl() {
        assertTrue(PrefabricatedTemplateExtrasSupport.isPlaceholderEnvUrl(null));
        assertTrue(PrefabricatedTemplateExtrasSupport.isPlaceholderEnvUrl(""));
        assertTrue(PrefabricatedTemplateExtrasSupport.isPlaceholderEnvUrl("http://127.0.0.1"));
        assertFalse(PrefabricatedTemplateExtrasSupport.isPlaceholderEnvUrl("http://localhost:8801"));
    }

    @Test
    @Order(11)
    @DisplayName("paramsFromEnvVariablesJson 转 kind=env")
    void paramsFromEnvVariablesJson() {
        List<PrefabParam> params = PrefabricatedTemplateExtrasSupport.paramsFromEnvVariablesJson(
                "[{\"key\":\"timeout\",\"remark\":\"毫秒\",\"value\":5000}]");
        assertEquals(1, params.size());
        assertEquals("env", params.get(0).getKind());
        assertEquals("timeout", params.get(0).getName());
        assertEquals(5000, params.get(0).getValue());
        assertEquals("毫秒", params.get(0).getRemark());
    }

    @Test
    @Order(12)
    @DisplayName("unbindGraphApis 把项目 apiId 改回合成 id")
    void unbindGraphApis_rewritesProjectIds() {
        // 前提：图内 HTTP 绑项目主键 101
        String graph = "{\"nodes\":[{\"id\":\"h1\",\"type\":\"http\",\"data\":{"
                + "\"testProjectApiId\":\"101\",\"apiPath\":\"/login\"}}],\"edges\":[]}";

        String unbound = PrefabricatedTemplateExtrasSupport.unbindGraphApis(
                graph, Map.of("101", "900001"));

        // 期望：换成合成 id；collect 仍能读到
        assertTrue(unbound.contains("900001"));
        assertFalse(unbound.contains("\"101\""));
        assertEquals(List.of("101"), PrefabricatedTemplateExtrasSupport.collectGraphHttpApiIds(graph));
        assertTrue(PrefabricatedTemplateExtrasSupport.graphHasHttpExtracts(
                "{\"nodes\":[{\"type\":\"http\",\"data\":{\"extracts\":[{\"expr\":\"$.token\"}]}}]}"));
    }

    @Test
    @Order(13)
    @DisplayName("内置登录流通过 2.0 全量图校验")
    void builtinLoginFlow_passesFullValidation() {
        // 前提：管理端 Bearer 登录流（绑预制登录/探活口）
        // 期望：整图通过全量校验，可开跑
        JSONObject graph = builtinLoginGraph();

        GraphValidationResult result = new GraphJsonValidator(null).validateJson(graph.toJSONString());

        assertTrue(result.isOk(), () -> "errors=" + result.getErrors());
    }

    @Test
    @Order(14)
    @DisplayName("内置登录流为双入口 + entryKind 守卫返回")
    void builtinLoginFlow_dualEntryGuardedReturn() {
        // 前提：同一张登录图既要有场景入口，也要能被父流当子流挂载
        // 期望：子流入口带业务兜底、守卫按 run.entryKind 分流、返回挂 flow.out
        JSONObject graph = builtinLoginGraph();
        JSONObject subEntry = nodeOfType(graph, "subflow-entry");
        JSONObject subReturn = nodeOfType(graph, "subflow-return");

        assertNotNull(nodeOfType(graph, "scenario-entry"));
        assertNotNull(subEntry);
        assertEquals("NO_RETURN",
                subEntry.getJSONObject("data").getJSONObject("fallbackOut").getString("code"));
        assertEquals("flow.out", subReturn.getJSONObject("data").getString("from"));
        assertFalse(subReturn.getJSONObject("data").containsKey("status"));
        assertTrue(hasEntryKindGuard(graph));
        assertTrue(hasEdge(graph, "login_http", "pack_out"));
        assertTrue(hasEdge(graph, "guard_entry", "n_ret"));
    }

    /** 内置登录流图（管理端 Bearer，绑定预制登录/探活口） */
    private static JSONObject builtinLoginGraph() {
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "管理端登录子流", "POST", "/login", "adminAuth", "token", "body", "$.token",
                "GET", "/getInfo", "9001", "9002", "登录", "探活");
        JSONArray arr = JSON.parseArray(flows);
        return arr.getJSONObject(0).getJSONObject("graphJson");
    }

    /** 按 id 找节点；无则 null */
    private static JSONObject nodeById(JSONObject graph, String id) {
        JSONArray nodes = graph.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (id.equals(node.getString("id"))) {
                return node;
            }
        }
        return null;
    }

    /** 按 type 找首个节点；无则 null */
    private static JSONObject nodeOfType(JSONObject graph, String type) {
        JSONArray nodes = graph.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (type.equals(node.getString("type"))) {
                return node;
            }
        }
        return null;
    }

    /** 是否存在「run.entryKind 非 scenario」的规范守卫分支 */
    private static boolean hasEntryKindGuard(JSONObject graph) {
        JSONArray nodes = graph.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (!"condition".equals(node.getString("type"))) {
                continue;
            }
            JSONArray branches = node.getJSONObject("data").getJSONArray("branches");
            for (int j = 0; j < branches.size(); j++) {
                JSONArray conditions = branches.getJSONObject(j).getJSONArray("conditions");
                for (int k = 0; k < conditions.size(); k++) {
                    JSONObject condition = conditions.getJSONObject(k);
                    if ("run.entryKind".equals(condition.getString("left"))
                            && "scenario".equals(condition.getString("right"))
                            && "ne".equals(condition.getString("operator"))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 是否存在指定 source→target 的边 */
    private static boolean hasEdge(JSONObject graph, String source, String target) {
        JSONArray edges = graph.getJSONArray("edges");
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (source.equals(edge.getString("source")) && target.equals(edge.getString("target"))) {
                return true;
            }
        }
        return false;
    }
}
