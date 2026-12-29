package com.qualitest.api.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 ImportLegacyNameGuard：项目模板包根级、authProfiles、素材、插件挂载只认允许出现的键名。
 * 预制接口与流图节点上的未知键不拦截。
 * 只扫对象键名，不认字符串值里的同名文本。
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ImportLegacyNameGuardTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 前提：模板包预制口顶层仍写 headers / cookies。
     * 期望：校验通过，不拦截预制口未知键。
     */
    @Test
    @Order(1)
    @DisplayName("正例：预制口顶层 headers/cookies 不拦截")
    void templateApi_headersCookies_ignored() throws Exception {
        JsonNode pack = MAPPER.readTree(
                "{\"templateName\":\"t\","
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\","
                        + "\"headers\":{},\"cookies\":{}}]}");
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(pack));
    }

    /**
     * 前提：模板包根级与 authProfiles、预制口、流均为允许字段。
     * 期望：校验通过。
     */
    @Test
    @Order(2)
    @DisplayName("正例：模板包契约字段通过")
    void templatePack_ok() throws Exception {
        String json = """
                {
                  "templateName": "t",
                  "authProfiles": [{"name":"t","headerName":"Authorization","headerValueTemplate":"Bearer {{asset.a.t}}"}],
                  "templateApis": [{
                    "apiName": "登录",
                    "apiPath": "/login",
                    "requestConfig": {"method":"POST","headerParams":[]},
                    "requestValue": {"auth":{"mode":"none"}}
                  }],
                  "templateFlows": []
                }
                """;
        JsonNode node = MAPPER.readTree(json);
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(node));
    }

    /**
     * 前提：库内模板预制口带 designHints。
     * 期望：校验通过，预制口未知键不拦截。
     */
    @Test
    @Order(3)
    @DisplayName("正例：库内模板 apis 含 designHints 不拦截")
    void templateEntity_designHints_ignored() {
        TestProjectTemplate tpl = TestProjectTemplate.builder()
                .templateApis("[{\"apiName\":\"a\",\"apiPath\":\"/a\",\"designHints\":{}}]")
                .templateFlows("[]")
                .build();
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyTemplateEntity(tpl));
    }

    /**
     * 前提：模板包根级出现不允许的键（如旧名 apis）。
     * 期望：拒收并提示不支持该字段。
     */
    @Test
    @Order(4)
    @DisplayName("负例：模板包根级未知字段拒收")
    void templatePack_unknownRootKey_rejected() throws Exception {
        JsonNode node = MAPPER.readTree(
                "{\"templateName\":\"t\",\"apis\":[],\"templateApis\":[]}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(node));
        assertTrue(ex.getMessage().contains("apis"));
        assertTrue(ex.getMessage().contains("不支持字段"));
    }

    /**
     * 前提：模板包根级含 formatVersion（不在允许键列表内）。
     * 期望：拒收。
     */
    @Test
    @Order(5)
    @DisplayName("负例：模板包 formatVersion 拒收")
    void templatePack_formatVersion_rejected() throws Exception {
        JsonNode node = MAPPER.readTree(
                "{\"formatVersion\":1,\"templateName\":\"t\","
                        + "\"authProfiles\":[{\"name\":\"t\"}],"
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\"}]}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(node));
        assertTrue(ex.getMessage().contains("formatVersion"));
        assertTrue(ex.getMessage().contains("不支持字段"));
    }

    /**
     * 前提：预制接口条目带契约外键 authConfig。
     * 期望：不拦截。
     */
    @Test
    @Order(6)
    @DisplayName("正例：预制口未知字段不拦截")
    void templateApi_unknownField_ignored() throws Exception {
        JsonNode pack = MAPPER.readTree(
                "{\"templateName\":\"t\","
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\",\"authConfig\":{\"mode\":\"none\"}}]}");
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(pack));
    }

    /**
     * 前提：模板流节点 data 带 callMode。
     * 期望：校验通过，流图未知键不拦截。
     */
    @Test
    @Order(7)
    @DisplayName("正例：模板流节点 callMode 不拦截")
    void templateFlow_callMode_ignored() throws Exception {
        String json = """
                {
                  "templateName": "t",
                  "templateApis": [{"apiName":"a","apiPath":"/a"}],
                  "templateFlows": [{
                    "flowName": "f",
                    "graphJson": {
                      "nodes": [{"id":"n1","data":{"callMode":"project"}}],
                      "edges": []
                    }
                  }]
                }
                """;
        JsonNode node = MAPPER.readTree(json);
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(node));
    }

    /**
     * 前提：authProfiles 条目带不允许的 id。
     * 期望：拒收。
     */
    @Test
    @Order(8)
    @DisplayName("负例：authProfiles 条目未知字段拒收")
    void templateAuthProfile_unknownField_rejected() throws Exception {
        JsonNode pack = MAPPER.readTree(
                "{\"templateName\":\"t\","
                        + "\"authProfiles\":[{\"name\":\"t\",\"id\":\"p1\",\"headerName\":\"Authorization\","
                        + "\"headerValueTemplate\":\"Bearer {{asset.a.t}}\"}],"
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\","
                        + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}}]}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(pack));
        assertTrue(ex.getMessage().contains("id"));
    }

    /**
     * 前提：authProfiles.credential 带不允许的 secret。
     * 期望：拒收。
     */
    @Test
    @Order(9)
    @DisplayName("负例：authProfiles.credential 未知字段拒收")
    void templateAuthCredential_unknownField_rejected() throws Exception {
        JsonNode pack = MAPPER.readTree(
                "{\"templateName\":\"t\","
                        + "\"authProfiles\":[{\"name\":\"t\",\"credential\":{\"asset\":\"a\",\"secret\":\"x\"}}],"
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\","
                        + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}}]}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(pack));
        assertTrue(ex.getMessage().contains("secret"));
    }

    /**
     * 前提：库内模板 authProfiles 带不允许的 authConfig。
     * 期望：拒收。
     */
    @Test
    @Order(10)
    @DisplayName("负例：库内模板 authProfiles 含未知字段拒收")
    void templateEntity_authProfiles_unknownField_rejected() {
        TestProjectTemplate tpl = TestProjectTemplate.builder()
                .authProfiles("[{\"name\":\"t\",\"authConfig\":{}}]")
                .templateApis("[]")
                .build();
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplateEntity(tpl));
        assertTrue(ex.getMessage().contains("authConfig"));
    }
}
