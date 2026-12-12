package com.qualitest.project.auth;

import com.qualitest.api.model.ApiAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.PrefabricatedApi;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.project.auth.CredentialTargetSupport.CredentialTarget;
import com.qualitest.common.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测项目鉴权配置解析、模板预制接口规范化、补模板提示与托管头。
 * 覆盖：空配置；Profile 不再携带接口列表（存量 apis 读入忽略、写出不含）；
 * 内置预制口 requestValue.auth.mode；预制口缺 / 非法 mode 拒收、mode 规范小写、method+path 去重、业务字段透传；
 * 补模板提示只看「有 Profile 且项目接口数为 0」；凭证目标在托管头。
 * 单跑：{@code mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ProjectAuthConfigSupportTest}
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProjectAuthConfigSupportTest {

    /**
     * 前提：通用上传种子 Profile + RuoYi 三口。
     * 期望：单 Profile 名「RuoYi Bearer」、托管头 asset.adminAuth.token、写出不含 apis；
     * 登录 / 验证码口 requestValue.auth.mode=none，登录测值带口令占位、响应结构含 token。
     */
    @Test
    @Order(1)
    @DisplayName("通用种子：RuoYi Bearer Profile 无 apis、三口 auth 在 requestValue")
    void ruoyiBearerTemplate_conservative() {
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.ruoyiBearerTemplate();
        List<PrefabricatedApi> apis = ProjectAuthConfigSupport.ruoyiBearerApis();

        assertFalse(ProjectAuthConfigSupport.isEmpty(cfg));
        assertEquals(1, cfg.getAuthProfiles().size());
        assertEquals("RuoYi Bearer", cfg.getAuthProfiles().get(0).getName());
        assertEquals("Authorization", cfg.getAuthProfiles().get(0).getHeaderName());
        assertEquals("Bearer {{asset.adminAuth.token}}",
                cfg.getAuthProfiles().get(0).getHeaderValueTemplate());
        assertNull(ProjectAuthConfigSupport.resolveProfileId("/system/user/list", cfg));
        PrefabricatedApi login = findApi(apis, "POST", "/login");
        assertNotNull(login);
        assertEquals("none", ProjectAuthConfigSupport.prefabricatedAuthMode(login));
        PrefabricatedApi captcha = findApi(apis, "GET", "/captchaImage");
        assertNotNull(captcha);
        assertEquals("none", ProjectAuthConfigSupport.prefabricatedAuthMode(captcha));
        assertNull(findApi(apis, "POST", "/api/account/auth/login"));
        assertTrue(String.valueOf(login.getRequestValue()).contains("{{asset.adminAuth.username}}"));
        assertTrue(String.valueOf(login.getResponseConfig()).contains("token"));
        String roundtripJson = ProjectAuthConfigSupport.toJson(cfg);
        assertFalse(roundtripJson.contains("\"apis\""));
        ProjectAuthConfig roundtrip = ProjectAuthConfigSupport.parse(roundtripJson);
        assertEquals("Bearer {{asset.adminAuth.token}}",
                roundtrip.getAuthProfiles().get(0).getHeaderValueTemplate());
    }

    /**
     * 前提：管理端在前 + 客户端夹具；客户端预制口清单。
     * 期望：/api/ 命中客户端，/web/ 命中管理端，未命中前缀返回 null；客户端登录口 auth.mode=none。
     */
    @Test
    @Order(2)
    @DisplayName("双端夹具：前缀命中与未命中为 null")
    void adminThenClient_prefixHitAndMiss() {
        ProjectAuthConfig cfg = AuthProfileTestFixtures.adminThenClient();

        assertEquals(2, cfg.getAuthProfiles().size());
        assertNull(
                ProjectAuthConfigSupport.resolveProfileId("/other/ping", cfg));
        assertEquals(
                ProjectAuthConfigSupport.PROFILE_CLIENT,
                ProjectAuthConfigSupport.resolveProfileId("/api/account/auth/profile", cfg));
        assertEquals(
                ProjectAuthConfigSupport.PROFILE_ADMIN,
                ProjectAuthConfigSupport.resolveProfileId("/web/account/list", cfg));
        PrefabricatedApi clientLogin = findApi(
                ProjectAuthConfigSupport.clientBearerApis(), "POST", "/api/account/auth/login");
        assertNotNull(clientLogin);
        assertEquals("none", ProjectAuthConfigSupport.prefabricatedAuthMode(clientLogin));
    }

    /**
     * 前提：空配置。
     * 期望：isEmpty；resolve 返回 null。
     */
    @Test
    @Order(3)
    @DisplayName("空配置无 Profile")
    void emptyConfig_noProfiles() {
        assertTrue(ProjectAuthConfigSupport.isEmpty(ProjectAuthConfigSupport.empty()));
        assertTrue(ProjectAuthConfigSupport.isEmpty(ProjectAuthConfigSupport.parse(null)));
        assertNull(ProjectAuthConfigSupport.resolveProfileId("/api/x", ProjectAuthConfigSupport.empty()));
    }

    /**
     * 前提：有 Profile 的配置与空配置，分别搭配项目接口数 0 / null / 3。
     * 期望：有 Profile 且接口数为 0 或 null 时提示；接口数 3 不提示；空配置一律不提示。
     */
    @Test
    @Order(4)
    @DisplayName("补模板提示：有 Profile 且项目无接口")
    void needsAuthTemplateHint_byApiCount() {
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.ruoyiBearerTemplate();

        assertTrue(ProjectAuthConfigSupport.needsAuthTemplateHint(cfg, 0));
        assertTrue(ProjectAuthConfigSupport.needsAuthTemplateHint(cfg, null));
        assertFalse(ProjectAuthConfigSupport.needsAuthTemplateHint(cfg, 3));
        assertFalse(ProjectAuthConfigSupport.needsAuthTemplateHint(ProjectAuthConfigSupport.empty(), 0));
    }

    /**
     * 前提：双端 authProfiles JSON（托管头 + 路径前缀）。
     * 期望：解析成功；toJson 写出托管头。
     */
    @Test
    @Order(5)
    @DisplayName("parse 双端 JSON：托管头正确")
    void parse_dualProfiles_headers() {
        String raw = """
                [
                  {"id":"adminBearer","name":"管理端 Bearer",
                   "match":{"pathPrefix":["/system/","/monitor/","/tool/","/web/"]},
                   "headerName":"Authorization","headerValueTemplate":"Bearer {{asset.adminAuth.token}}"},
                  {"id":"clientBearer","name":"客户端 Bearer","match":{"pathPrefix":["/api/"]},
                   "headerName":"Authorization","headerValueTemplate":"Bearer {{asset.clientAuth.token}}"}
                ]
                """;
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.parse(raw);

        assertEquals("adminBearer", cfg.getAuthProfiles().get(0).getId());
        assertEquals("Authorization", cfg.getAuthProfiles().get(0).getHeaderName());
        assertEquals("Bearer {{asset.adminAuth.token}}",
                cfg.getAuthProfiles().get(0).getHeaderValueTemplate());
        assertEquals("Bearer {{asset.clientAuth.token}}",
                cfg.getAuthProfiles().get(1).getHeaderValueTemplate());
        String out = ProjectAuthConfigSupport.toJson(cfg);
        assertTrue(out.contains("headerName"));
        assertTrue(out.contains("headerValueTemplate"));
    }

    /**
     * 前提：扁平头 Profile，写入 normalizeToJson。
     * 期望：落库含扁平头，无 apis、嵌套 header、项目级匿名清单字段。
     */
    @Test
    @Order(6)
    @DisplayName("normalize 只写出当前形态")
    void normalizeToJson_writesFlatShape() {
        String raw = """
                [
                  {"id":"p1","name":"x",
                   "headerName":"Authorization","headerValueTemplate":"Bearer {{asset.adminAuth.token}}",
                   "apis":[{"apiPath":"/login","requestConfig":{"method":"POST"}}]}
                ]
                """;
        String stored = ProjectAuthConfigSupport.normalizeToJson(raw);

        assertFalse(stored.contains("defaultProfileId"));
        assertFalse(stored.contains("anonymousPathExact"));
        assertFalse(stored.contains("\"header\":"));
        assertFalse(stored.contains("\"apis\""));
        assertTrue(stored.contains("headerName"));
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.parse(stored);
        assertEquals("Authorization", cfg.getAuthProfiles().get(0).getHeaderName());
        assertEquals("Bearer {{asset.adminAuth.token}}",
                cfg.getAuthProfiles().get(0).getHeaderValueTemplate());
    }

    /**
     * 前提：托管头含 asset 占位符。
     * 期望：primaryTarget 解析出 entry/field。
     */
    @Test
    @Order(7)
    @DisplayName("primaryTarget：asset 托管头")
    void primaryTarget_fromAssetHeader() {
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.ruoyiBearerTemplate();
        CredentialTarget target = CredentialTargetSupport.primaryTarget(cfg.getAuthProfiles().get(0));
        assertNotNull(target);
        assertTrue(target.isAsset());
        assertEquals("adminAuth", target.entryKey());
        assertEquals("token", target.fieldPath());
        assertEquals("asset.adminAuth.token", target.displayPath());
    }

    /**
     * 前提：pathPrefix 为 "/"。
     * 期望：ServiceException，文案含禁止。
     */
    @Test
    @Order(8)
    @DisplayName("normalize：禁止 pathPrefix=/")
    void normalizeToJson_rejectsRootPrefix() {
        String raw = """
                [
                  {"id":"p1","name":"x","match":{"pathPrefix":["/"]},
                   "headerName":"Authorization","headerValueTemplate":"Bearer {{asset.adminAuth.token}}"}
                ]
                """;
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ProjectAuthConfigSupport.normalizeToJson(raw));
        assertTrue(ex.getMessage().contains("禁止"));
    }

    /**
     * 前提：两个 Profile 同 id。
     * 期望：ServiceException 含「重复」。
     */
    @Test
    @Order(9)
    @DisplayName("normalize：拒绝重复 Profile id")
    void normalizeToJson_rejectsDuplicateId() {
        String raw = """
                [
                  {"id":"same","headerName":"Authorization","headerValueTemplate":"Bearer a"},
                  {"id":"same","headerName":"Authorization","headerValueTemplate":"Bearer b"}
                ]
                """;
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ProjectAuthConfigSupport.normalizeToJson(raw));
        assertTrue(ex.getMessage().contains("重复"));
    }

    /**
     * 前提：空白 / 空数组。
     * 期望：落库 EMPTY_JSON（[]）。
     */
    @Test
    @Order(10)
    @DisplayName("normalize：空配置落 []")
    void normalizeToJson_empty() {
        assertEquals(ProjectAuthConfigSupport.EMPTY_JSON, ProjectAuthConfigSupport.normalizeToJson(""));
        assertEquals(ProjectAuthConfigSupport.EMPTY_JSON, ProjectAuthConfigSupport.normalizeToJson("[]"));
        assertTrue(ProjectAuthConfigSupport.isEmpty(
                ProjectAuthConfigSupport.parse(ProjectAuthConfigSupport.normalizeToJson("[]"))));
    }

    /**
     * 前提：预制口 requestValue.auth.mode 写成大写 NONE。
     * 期望：规范化后为小写 none；requestValue 其余字段保留。
     */
    @Test
    @Order(11)
    @DisplayName("模板预制口：auth.mode 规范为小写")
    void normalizeTemplateApis_canonicalizesMode() {
        PrefabricatedApi api = PrefabricatedApi.builder()
                .apiPath("/login")
                .requestConfig(Map.of("method", "POST"))
                .requestValue(requestValue("NONE", Map.of("username", "admin")))
                .build();

        List<PrefabricatedApi> out = ProjectAuthConfigSupport.normalizeTemplateApis(List.of(api), "模板「x」");

        assertEquals(1, out.size());
        assertEquals(ApiAuthConfig.MODE_NONE, ProjectAuthConfigSupport.prefabricatedAuthMode(out.get(0)));
        assertTrue(String.valueOf(out.get(0).getRequestValue()).contains("admin"));
    }

    /**
     * 前提：预制口无 requestValue、requestValue 无 auth、auth.mode 非法三种。
     * 期望：均抛业务异常，不默认写成 inherit；文案指明 requestValue.auth.mode。
     */
    @Test
    @Order(18)
    @DisplayName("模板预制口：缺 / 非法 auth.mode 拒收")
    void normalizeTemplateApis_rejectsMissingOrIllegalMode() {
        PrefabricatedApi noValue = PrefabricatedApi.builder()
                .apiPath("/login").requestConfig(Map.of("method", "POST")).build();
        PrefabricatedApi noAuth = PrefabricatedApi.builder()
                .apiPath("/login").requestConfig(Map.of("method", "POST"))
                .requestValue(Map.of("body", Map.of("a", 1))).build();
        PrefabricatedApi badMode = PrefabricatedApi.builder()
                .apiPath("/login").requestConfig(Map.of("method", "POST"))
                .requestValue(requestValue("guest", null)).build();

        ServiceException e1 = assertThrows(ServiceException.class,
                () -> ProjectAuthConfigSupport.normalizeTemplateApis(List.of(noValue), "模板「x」"));
        ServiceException e2 = assertThrows(ServiceException.class,
                () -> ProjectAuthConfigSupport.normalizeTemplateApis(List.of(noAuth), "模板「x」"));
        ServiceException e3 = assertThrows(ServiceException.class,
                () -> ProjectAuthConfigSupport.normalizeTemplateApis(List.of(badMode), "模板「x」"));
        assertTrue(e1.getMessage().contains("requestValue.auth.mode"));
        assertTrue(e2.getMessage().contains("requestValue.auth.mode"));
        assertTrue(e3.getMessage().contains("不支持"));
    }

    /**
     * 前提：预制口带描述、头、响应、测值、脚本；另有一条同 method+path 的重复口。
     * 期望：规范化后业务字段原样保留；重复口被去掉。
     */
    @Test
    @Order(12)
    @DisplayName("模板预制口：业务字段透传、method+path 去重")
    void normalizeTemplateApis_keepsFieldsAndDedups() {
        PrefabricatedApi full = PrefabricatedApi.builder()
                .apiName("登录")
                .apiPath("/login")
                .apiGroup("管理端.系统.登录")
                .apiDescription("管理端登录")
                .requestConfig(Map.of("method", "POST"))
                .headers(Map.of("X-Client", "qualitest"))
                .cookies(Map.of("sid", "1"))
                .responseConfig(Map.of("responses", List.of(Map.of("id", "ok"))))
                .requestValue(requestValue("none", Map.of("username", "admin")))
                .preRequestScript("pre()")
                .postRequestScript("post()")
                .build();
        PrefabricatedApi dup = PrefabricatedApi.builder()
                .apiPath("login")
                .requestConfig(Map.of("method", "POST"))
                .requestValue(requestValue("inherit", null))
                .build();

        List<PrefabricatedApi> out = ProjectAuthConfigSupport.normalizeTemplateApis(List.of(full, dup), "模板「x」");

        assertEquals(1, out.size());
        PrefabricatedApi api = out.get(0);
        assertEquals("管理端登录", api.getApiDescription());
        assertEquals("pre()", api.getPreRequestScript());
        assertEquals("post()", api.getPostRequestScript());
        assertTrue(String.valueOf(api.getHeaders()).contains("X-Client"));
        assertTrue(String.valueOf(api.getCookies()).contains("sid"));
        assertTrue(String.valueOf(api.getResponseConfig()).contains("ok"));
        assertTrue(String.valueOf(api.getRequestValue()).contains("admin"));
        assertEquals("none", ProjectAuthConfigSupport.prefabricatedAuthMode(api));
    }

    /**
     * 前提：单端 RuoYi 模板托管头。
     * 期望：primaryTarget 为 asset.adminAuth.token。
     */
    @Test
    @Order(13)
    @DisplayName("primaryTarget：单端模板托管头")
    void primaryTarget_ruoyiTemplateHeader() {
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.ruoyiBearerTemplate();

        assertEquals("asset.adminAuth.token",
                CredentialTargetSupport.primaryTarget(cfg.getAuthProfiles().get(0)).displayPath());
    }

    /**
     * 前提：管理端在前的双端夹具。
     * 期望：两端 primaryTarget 不同。
     */
    @Test
    @Order(14)
    @DisplayName("双端 Profile 各有 asset 目标")
    void dualProfiles_assetTargetOnProfile() {
        String stored = ProjectAuthConfigSupport.toJson(AuthProfileTestFixtures.adminThenClient());
        ProjectAuthConfig cfg = ProjectAuthConfigSupport.parse(stored);

        CredentialTarget admin = CredentialTargetSupport.primaryTarget(cfg.getAuthProfiles().get(0));
        CredentialTarget client = CredentialTargetSupport.primaryTarget(cfg.getAuthProfiles().get(1));
        assertEquals("asset.adminAuth.token", admin.displayPath());
        assertEquals("asset.clientAuth.token", client.displayPath());
    }

    /**
     * 前提：双 Profile 各写不同 successValues。
     * 期望：按 path 命中对应约定；无约定 Profile 回落 DEFAULT。
     */
    @Test
    @Order(15)
    @DisplayName("双端不同约定：path 命中与 DEFAULT")
    void dualProfiles_resolveResponseConventionByPath() {
        Map<String, Object> adminConv = Map.of(
                "codePath", "code",
                "successValues", List.of(200),
                "messagePath", "msg",
                "dataPath", "data");
        Map<String, Object> clientConv = Map.of(
                "codePath", "errno",
                "successValues", List.of(0),
                "messagePath", "errmsg",
                "dataPath", "result");
        ProjectAuthConfig base = AuthProfileTestFixtures.adminThenClient();
        ProjectAuthProfile admin = base.getAuthProfiles().get(0);
        ProjectAuthProfile client = base.getAuthProfiles().get(1);
        ProjectAuthProfile bare = ProjectAuthConfig.ProjectAuthProfile.builder()
                .id("bare")
                .name("无约定")
                .headerName("X-Token")
                .headerValueTemplate("{{asset.bare.token}}")
                .build();
        ProjectAuthConfig cfg = ProjectAuthConfig.builder()
                .authProfiles(List.of(
                        ProjectAuthConfig.ProjectAuthProfile.builder()
                                .id(admin.getId())
                                .name(admin.getName())
                                .match(admin.getMatch())
                                .headerName(admin.getHeaderName())
                                .headerValueTemplate(admin.getHeaderValueTemplate())
                                .responseConvention(adminConv)
                                .build(),
                        ProjectAuthConfig.ProjectAuthProfile.builder()
                                .id(client.getId())
                                .name(client.getName())
                                .match(client.getMatch())
                                .headerName(client.getHeaderName())
                                .headerValueTemplate(client.getHeaderValueTemplate())
                                .responseConvention(clientConv)
                                .build(),
                        bare))
                .build();

        String adminJson = ProjectAuthConfigSupport.resolveResponseConventionJson("/system/user/list", cfg);
        String clientJson = ProjectAuthConfigSupport.resolveResponseConventionJson(
                "/api/account/auth/profile", cfg);
        String bareJson = ProjectAuthConfigSupport.conventionJsonOf(bare);

        assertTrue(adminJson.contains("\"successValues\":[200]"));
        assertTrue(clientJson.contains("\"successValues\":[0]"));
        assertTrue(clientJson.contains("\"codePath\":\"errno\""));
        assertEquals(com.qualitest.project.support.ResponseConventionSupport.DEFAULT_JSON, bareJson);
    }

    /**
     * 前提：非法 JSON。
     * 期望：抛业务异常。
     */
    @Test
    @Order(17)
    @DisplayName("非法 auth JSON 抛错")
    void parse_illegalThrows() {
        assertThrows(ServiceException.class, () -> ProjectAuthConfigSupport.parse("{"));
    }

    /** 组装 requestValue：auth.mode 与可选 body。 */
    private static Map<String, Object> requestValue(String mode, Map<String, Object> body) {
        Map<String, Object> rv = new LinkedHashMap<>();
        if (body != null) {
            rv.put("body", body);
        }
        rv.put("auth", Map.of("mode", mode));
        return rv;
    }

    /** 按 method+path 在预制口清单中查找；无则 null。 */
    private static PrefabricatedApi findApi(List<PrefabricatedApi> apis, String method, String path) {
        for (PrefabricatedApi api : apis) {
            if (path.equals(api.getApiPath())
                    && method.equalsIgnoreCase(ProjectAuthConfigSupport.prefabricatedHttpMethod(api))) {
                return api;
            }
        }
        return null;
    }
}
