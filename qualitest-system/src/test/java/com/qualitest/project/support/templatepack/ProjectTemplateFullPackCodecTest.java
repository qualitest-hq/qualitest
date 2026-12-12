package com.qualitest.project.support.templatepack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qualitest.api.util.ImportLegacyNameGuard;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectTemplate;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 项目模板包编解码单测。
 * 覆盖：往返保留 flows / authProfiles / templateAssets、空 flows、根级未知字段拒收、
 * formatVersion 过大或缺省拒绝、authProfiles 缺失或非 1 条拒绝、素材缺 key 时 parseParams 跳过。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ProjectTemplateFullPackCodecTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProjectTemplateFullPackCodecTest {

    private static final String ONE_PROFILE = "\"authProfiles\": [{\"name\":\"p\",\"headerName\":\"Authorization\","
            + "\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}]";

    private final ProjectTemplateFullPackCodec codec = new ProjectTemplateFullPackCodec();
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * 前提：实体含非空 templateFlows、单条 authProfiles、按 key 的素材。
     * 期望：导出写 authProfiles / templateAssets，导入后名称、流、Profile、素材都还在，formatVersion=1。
     */
    @Test
    @Order(1)
    @DisplayName("模板包 round-trip 保留 flows / authProfiles / templateAssets")
    void pack_roundTrip_keepsFlows() throws Exception {
        TestProjectTemplate entity = TestProjectTemplate.builder()
                .templateName("Pack Demo")
                .authProfiles("[{\"name\":\"Pack Demo\",\"match\":{\"pathPrefix\":[\"/api/\"]},"
                        + "\"headerName\":\"Authorization\",\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}]")
                .templateApis("[{\"apiName\":\"登录\",\"apiPath\":\"/login\"}]")
                .templateAssets("[{\"key\":\"adminAuth\",\"value\":{\"username\":\"a\"}}]")
                .templateEnvs("[{\"envName\":\"local\",\"envUrl\":\"http://127.0.0.1:8800\"}]")
                .templateFlows("[{\"flowName\":\"登录\",\"graphJson\":{\"nodes\":[],\"edges\":[]}}]")
                .templatePrompts("[]")
                .enableStatus(1)
                .sortNum(10)
                .build();

        Map<String, Object> pack = codec.toPack(entity);
        JsonNode node = mapper.valueToTree(pack);
        TestProjectTemplate back = codec.fromPack(node);

        assertEquals(1, pack.get("formatVersion"));
        assertTrue(pack.containsKey("authProfiles"));
        assertTrue(pack.containsKey("templateAssets"));
        assertEquals("Pack Demo", back.getTemplateName());
        assertTrue(back.getTemplateFlows().contains("登录"));
        assertTrue(back.getTemplateApis().contains("/login"));
        assertTrue(back.getAuthProfiles().contains("/api/"));
        assertTrue(back.getTemplateAssets().contains("adminAuth"));
        assertEquals(1, codec.summaryOf(back).get("flowCount"));
        assertEquals(1, codec.summaryOf(back).get("assetCount"));
        assertFalse(codec.summaryOf(back).containsKey("kind"));
    }

    /**
     * 前提：flows=[]，authProfiles 单条。
     * 期望：落库 flows 为 []，flowCount=0。
     */
    @Test
    @Order(2)
    @DisplayName("模板包允许 templateFlows 为空数组")
    void pack_emptyFlows_ok() throws Exception {
        String json = """
                {
                  "formatVersion": 1,
                  "templateName": "No Flow Pack",
                  %s,
                  "templateApis": [{"apiName":"登录","apiPath":"/login"}],
                  "templateFlows": []
                }
                """.formatted(ONE_PROFILE);
        JsonNode node = mapper.readTree(json);

        TestProjectTemplate entity = codec.fromPack(node);

        assertEquals("[]", entity.getTemplateFlows());
        assertEquals(0, codec.summaryOf(entity).get("flowCount"));
    }

    /**
     * 前提：根级含契约外的 apis 键。
     * 期望：ImportLegacyNameGuard 拒收并提示不支持该字段。
     */
    @Test
    @Order(3)
    @DisplayName("根级未知字段则 Guard 拒收")
    void unknownRootKey_guard_rejects() throws Exception {
        String json = """
                {
                  "formatVersion": 1,
                  "templateName": "Bad Root",
                  "apis": [{"name":"登录","path":"/login"}],
                  "templateApis": [{"apiName":"登录","apiPath":"/login"}]
                }
                """;
        JsonNode node = mapper.readTree(json);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> ImportLegacyNameGuard.assertNoLegacyTemplatePack(node));
        assertTrue(ex.getMessage().contains("不支持字段"));
        assertTrue(ex.getMessage().contains("apis"));
    }

    /**
     * 前提：无 templateApis。
     * 期望：fromPack 抛业务异常。
     */
    @Test
    @Order(4)
    @DisplayName("缺 templateApis 则 fromPack 拒绝")
    void missingTemplateApis_fromPack_fails() throws Exception {
        String json = """
                {
                  "formatVersion": 1,
                  "templateName": "No Apis",
                  %s
                }
                """.formatted(ONE_PROFILE);
        JsonNode node = mapper.readTree(json);

        ServiceException ex = assertThrows(ServiceException.class, () -> codec.fromPack(node));
        assertTrue(ex.getMessage().contains("templateApis"));
    }

    /**
     * 前提：formatVersion=99。
     * 期望：校验与导入都抛业务异常。
     */
    @Test
    @Order(5)
    @DisplayName("formatVersion 过大则拒绝")
    void formatVersion_tooHigh_fails() throws Exception {
        String json = """
                {
                  "formatVersion": 99,
                  "templateName": "Future",
                  "templateApis": [{"apiName":"x","apiPath":"/x"}]
                }
                """;
        JsonNode node = mapper.readTree(json);

        assertThrows(ServiceException.class, () -> codec.assertFormatVersion(node));
        assertThrows(ServiceException.class, () -> codec.fromPack(node));
    }

    /**
     * 前提：无 formatVersion。
     * 期望：校验与导入都抛业务异常。
     */
    @Test
    @Order(6)
    @DisplayName("缺 formatVersion 则拒绝")
    void formatVersion_missing_fails() throws Exception {
        String json = """
                {
                  "templateName": "No Version",
                  "templateApis": [{"apiName":"登录","apiPath":"/login"}]
                }
                """;
        JsonNode node = mapper.readTree(json);

        assertThrows(ServiceException.class, () -> codec.assertFormatVersion(node));
        assertThrows(ServiceException.class, () -> codec.fromPack(node));
    }

    /**
     * 前提：缺 authProfiles，或 authProfiles 有 2 条。
     * 期望：导入均抛业务异常；2 条时提示须恰好 1 条。
     */
    @Test
    @Order(7)
    @DisplayName("authProfiles 缺失或非 1 条则拒绝")
    void authProfiles_notSingle_fails() throws Exception {
        JsonNode missing = mapper.readTree("""
                {"formatVersion": 1, "templateName": "No Profile",
                 "templateApis": [{"apiName":"登录","apiPath":"/login"}]}
                """);
        JsonNode two = mapper.readTree("""
                {"formatVersion": 1, "templateName": "Two Profiles",
                 "authProfiles": [{"name":"a"},{"name":"b"}],
                 "templateApis": [{"apiName":"登录","apiPath":"/login"}]}
                """);

        assertThrows(ServiceException.class, () -> codec.fromPack(missing));
        ServiceException ex = assertThrows(ServiceException.class, () -> codec.fromPack(two));
        assertTrue(ex.getMessage().contains("须恰好 1 条"));
    }

    /**
     * 前提：templateAssets 条目只有 name、无 key。
     * 期望：fromPack 成功落库原文，parseParams 跳过该行。
     */
    @Test
    @Order(8)
    @DisplayName("templateAssets 缺 key 时 fromPack 成功且 parseParams 跳过")
    void templateAssets_missingKey_skippedOnParse() throws Exception {
        String json = """
                {
                  "formatVersion": 1,
                  "templateName": "Asset No Key",
                  %s,
                  "templateApis": [{"apiName":"登录","apiPath":"/login"}],
                  "templateAssets": [{"name":"adminAuth","value":{"username":"a"}}]
                }
                """.formatted(ONE_PROFILE);
        JsonNode node = mapper.readTree(json);

        TestProjectTemplate entity = codec.fromPack(node);

        assertTrue(entity.getTemplateAssets().contains("name"));
        assertFalse(entity.getTemplateAssets().contains("\"key\""));
        assertTrue(PrefabricatedTemplateExtrasSupport.parseParams(entity.getTemplateAssets()).isEmpty());
    }
}