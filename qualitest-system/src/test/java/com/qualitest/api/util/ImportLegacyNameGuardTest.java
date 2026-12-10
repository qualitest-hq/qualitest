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
 * 测 ImportLegacyNameGuard：导入链路拒收废弃字段名。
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
     * 前提：请求/响应与顶层均为新字段名。
     * 期望：不抛异常。
     */
    @Test
    @Order(1)
    @DisplayName("正例：新契约 API 导入通过")
    void assertNoLegacyApiImport_newNames_ok() {
        ApiImportParams params = ApiImportParams.builder()
                .apiList(List.of(okItem()))
                .build();
        assertDoesNotThrow(() -> ImportLegacyNameGuard.assertNoLegacyApiImport(params));
    }

    /**
     * 前提：requestConfig 含 declaredHeaders 键。
     * 期望：拒收且提示升级插件。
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
        assertTrue(ex.getMessage().contains("升级"));
    }

    @Test
    @Order(3)
    @DisplayName("负例：testValueConfig 拒收")
    void testValueConfig_rejected() {
        ApiImportParams.ApiImportItem item = okItem();
        item.setTestValueConfig("{}");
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
        item.setDesignHints("x");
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
                  "formatVersion": 1,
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
    @DisplayName("正例：完整包新字段通过")
    void templatePack_newNames_ok() throws Exception {
        String json = """
                {
                  "formatVersion": 1,
                  "templateName": "t",
                  "templateApis": [{
                    "apiName": "登录",
                    "apiPath": "/login",
                    "requestConfig": {"method":"POST","headerParams":[]}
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
}