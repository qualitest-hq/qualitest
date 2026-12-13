package com.qualitest.api.util;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qualitest.api.params.ApiImportParams;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 ImportLegacyNameGuard：导入链路只认当前契约字段。
 * 边界：只扫对象键名，不认字符串值里的同名文本。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ImportLegacyNameGuardTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ImportLegacyNameGuardTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ApiImportParams.ApiImportItem okItem() {
        return ApiImportParams.ApiImportItem.builder()
                .apiName("ping")
                .apiPath("/ping")
                .apiGroup("默认分组")
                .requestConfig("{\"method\":\"GET\",\"headerParams\":[],\"queryParams\":[],\"pathParams\":[]}")
                .responseConfig("{\"responses\":[{\"id\":\"r1\",\"httpStatus\":200}]}")
                .build();
    }

    /**
     * 前提：请求/响应与顶层均为当前契约字段。
     * 期望：不抛异常。
     */
    @Test
    @Order(1)
    @DisplayName("正例：契约 API 导入通过")
    void assertNoLegacyApiImport_ok() {
        ApiImportParams params = ApiImportParams.builder()
                .apiList(List.of(okItem()))
                .build();
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyApiImport(params));
    }

    /**
     * 前提：requestConfig 含 declaredHeaders 键。
     * 期望：拒收。
     */
    @Test
    @Order(2)
    @DisplayName("负例：declaredHeaders 拒收")
    void declaredHeaders_rejected() {
        ApiImportParams.ApiImportItem item = okItem();
        item.setRequestConfig("{\"method\":\"GET\",\"declaredHeaders\":[]}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(
                        ApiImportParams.builder().apiList(List.of(item)).build()));
        assertTrue(ex.getMessage().contains("declaredHeaders"));
        assertTrue(ex.getMessage().contains("不支持字段"));
    }

    @Test
    @Order(3)
    @DisplayName("负例：testValueConfig 拒收")
    void testValueConfig_rejected() {
        ApiImportParams.ApiImportItem item = okItem();
        item.putUnknownField("testValueConfig", "{}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(
                        ApiImportParams.builder().apiList(List.of(item)).build()));
        assertTrue(ex.getMessage().contains("testValueConfig"));
    }

    @Test
    @Order(4)
    @DisplayName("负例：designHints 拒收")
    void designHints_rejected() {
        ApiImportParams.ApiImportItem item = okItem();
        item.putUnknownField("designHints", "x");
        assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(
                        ApiImportParams.builder().apiList(List.of(item)).build()));
    }

    @Test
    @Order(5)
    @DisplayName("负例：configVersion 拒收")
    void configVersion_rejected() {
        ApiImportParams.ApiImportItem item = okItem();
        item.setResponseConfig("{\"configVersion\":1,\"responses\":[]}");
        assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(
                        ApiImportParams.builder().apiList(List.of(item)).build()));
    }

    /**
     * 前提：上传 JSON 经 Jackson 绑定为 ApiImportParams，顶层带 configVersion，条目带 testValueConfig。
     * 期望：未知键被收集到 unknownFields，守卫仍整批拒收。
     */
    @Test
    @Order(20)
    @DisplayName("负例：反序列化后的不支持键仍被拒收")
    void deserializedImport_unsupportedKeys_rejected() throws Exception {
        String itemOnly = "{\"apiList\":[{\"apiName\":\"ping\",\"apiPath\":\"/ping\",\"testValueConfig\":{}}]}";
        ApiImportParams byItem = MAPPER.readValue(itemOnly, ApiImportParams.class);
        ServiceException itemEx = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(byItem));
        assertTrue(itemEx.getMessage().contains("testValueConfig"));

        String rootOnly = "{\"configVersion\":1,\"apiList\":[{\"apiName\":\"ping\",\"apiPath\":\"/ping\"}]}";
        ApiImportParams byRoot = MAPPER.readValue(rootOnly, ApiImportParams.class);
        ServiceException rootEx = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(byRoot));
        assertTrue(rootEx.getMessage().contains("configVersion"));
    }

    @Test
    @Order(6)
    @DisplayName("负例：examplesById 拒收")
    void examplesById_rejected() {
        ApiImportParams.ApiImportItem item = okItem();
        item.setResponseConfig("{\"responses\":[{\"id\":\"r\",\"examplesById\":{}}]}");
        assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyApiImport(
                        ApiImportParams.builder().apiList(List.of(item)).build()));
    }

    @Test
    @Order(7)
    @DisplayName("负例：MCP item declaredHeaders 拒收")
    void mcpItem_declaredHeaders_rejected() {
        JSONObject item = new JSONObject();
        item.put("method", "GET");
        item.put("path", "/x");
        item.put("name", "x");
        item.put("declaredHeaders", List.of());
        assertThrows(ServiceException.class, () -> ImportLegacyNameGuard.assertNoLegacyMcpRawItem(item));
    }

    @Test
    @Order(8)
    @DisplayName("负例：模板流节点 callMode 拒收")
    void templateFlow_callMode_rejected() throws Exception {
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
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(node));
        assertTrue(ex.getMessage().contains("callMode"));
    }

    @Test
    @Order(9)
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

    @Test
    @Order(10)
    @DisplayName("负例：库内模板 apis 含 designHints 拒收")
    void templateEntity_designHints_rejected() {
        TestProjectTemplate tpl = TestProjectTemplate.builder()
                .templateApis("[{\"apiName\":\"a\",\"apiPath\":\"/a\",\"designHints\":{}}]")
                .templateFlows("[]")
                .build();
        assertThrows(ServiceException.class, () -> ImportLegacyNameGuard.assertNoLegacyTemplateEntity(tpl));
    }

    /**
     * 前提：模板包根级出现契约外字段。
     * 期望：拒收并提示不支持该字段。
     */
    @Test
    @Order(11)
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
     * 前提：模板包根级含 formatVersion。
     * 期望：拒收。
     */
    @Test
    @Order(12)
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
     * 前提：预制口带契约外字段。
     * 期望：拒收。
     */
    @Test
    @Order(13)
    @DisplayName("负例：预制口未知字段拒收")
    void templateApi_unknownField_rejected() throws Exception {
        JsonNode pack = MAPPER.readTree(
                "{\"templateName\":\"t\","
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\",\"authConfig\":{\"mode\":\"none\"}}]}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(pack));
        assertTrue(ex.getMessage().contains("authConfig"));
    }

    /**
     * 前提：预制提示词条目带契约外字段。
     * 期望：拒收。
     */
    @Test
    @Order(14)
    @DisplayName("负例：预制提示词未知字段拒收")
    void templatePrompts_unknownField_rejected() throws Exception {
        JsonNode pack = MAPPER.readTree(
                "{\"templateName\":\"t\","
                        + "\"templateApis\":[{\"apiName\":\"a\",\"apiPath\":\"/a\","
                        + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}}],"
                        + "\"templatePrompts\":[{\"title\":\"x\",\"templateTitle\":\"t\",\"templateContent\":\"c\"}]}");

        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(pack));
        assertTrue(ex.getMessage().contains("title"));
    }

    @Test
    @Order(15)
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

    @Test
    @Order(16)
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

    @Test
    @Order(17)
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
