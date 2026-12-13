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
 * 覆盖：往返保留 flows / authProfiles / templateAssets / templatePluginMounts、空 flows、
 * 根级未知字段拒收、authProfiles 缺失或空拒、多条合法、素材缺 key 时 parseParams 跳过、
 * 插件挂载往返与缺省空数组。
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProjectTemplateFullPackCodecTest {

    private static final String ONE_PROFILE = "\"authProfiles\": [{\"name\":\"p\",\"headerName\":\"Authorization\","
            + "\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}]";

    private final ProjectTemplateFullPackCodec codec = new ProjectTemplateFullPackCodec();
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * 前提：实体含非空 templateFlows、单条 authProfiles、按 key 的素材、一条插件挂载。
     * 期望：导出含上述数组字段；导入后名称、流、端、素材、挂载都还在，摘要计数正确。
     */
    @Test
    @Order(1)
    @DisplayName("模板包 round-trip 保留 flows / authProfiles / assets / pluginMounts")
    void pack_roundTrip_keepsFlows() throws Exception {
        TestProjectTemplate entity = TestProjectTemplate.builder()
                .templateName("Pack Demo")
                .authProfiles("[{\"name\":\"Pack Demo\",\"match\":{\"pathPrefix\":[\"/api/\"]},"
                        + "\"headerName\":\"Authorization\",\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}]")
                .templateApis("[{\"apiName\":\"登录\",\"apiPath\":\"/login\"}]")
                .templateAssets("[{\"key\":\"adminAuth\",\"value\":{\"username\":\"a\"}}]")
                .templateEnvs("[{\"envName\":\"local\",\"envUrl\":\"http://127.0.0.1:8800\"}]")
                .templateFlows("[{\"flowName\":\"登录\",\"graphJson\":{\"nodes\":[],\"edges\":[]}}]")
                .templatePluginMounts("[{\"pluginId\":\"qualitest.sut-db-archive-point\",\"mountJson\":{\"bindAlias\":\"demo\"}}]")
                .enableStatus(1)
                .sortNum(10)
                .build();

        Map<String, Object> pack = codec.toPack(entity);
        JsonNode node = mapper.valueToTree(pack);
        TestProjectTemplate back = codec.fromPack(node);

        assertTrue(pack.containsKey("authProfiles"));
        assertTrue(pack.containsKey("templateAssets"));
        assertTrue(pack.containsKey("templatePluginMounts"));
        assertEquals("Pack Demo", back.getTemplateName());
        assertTrue(back.getTemplateFlows().contains("登录"));
        assertTrue(back.getTemplateApis().contains("/login"));
        assertTrue(back.getAuthProfiles().contains("/api/"));
        assertTrue(back.getTemplateAssets().contains("adminAuth"));
        assertTrue(back.getTemplatePluginMounts().contains("qualitest.sut-db-archive-point"));
        assertEquals(1, codec.summaryOf(back).get("flowCount"));
        assertEquals(1, codec.summaryOf(back).get("assetCount"));
        assertEquals(1, codec.summaryOf(back).get("pluginMountCount"));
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
                  "templateName": "No Apis",
                  %s
                }
                """.formatted(ONE_PROFILE);
        JsonNode node = mapper.readTree(json);

        ServiceException ex = assertThrows(ServiceException.class, () -> codec.fromPack(node));
        assertTrue(ex.getMessage().contains("templateApis"));
    }

    /**
     * 前提：缺 authProfiles，或 authProfiles 为空数组。
     * 期望：导入抛业务异常；两条对象则合法。
     */
    @Test
    @Order(5)
    @DisplayName("authProfiles 缺失或空拒，多条合法")
    void authProfiles_atLeastOne() throws Exception {
        JsonNode missing = mapper.readTree("""
                {"templateName": "No Profile",
                 "templateApis": [{"apiName":"登录","apiPath":"/login"}]}
                """);
        JsonNode empty = mapper.readTree("""
                {"templateName": "Empty Profile",
                 "authProfiles": [],
                 "templateApis": [{"apiName":"登录","apiPath":"/login"}]}
                """);
        JsonNode two = mapper.readTree("""
                {"templateName": "Two Profiles",
                 "authProfiles": [
                   {"name":"管理端 Bearer","headerName":"Authorization",
                    "headerValueTemplate":"Bearer {{asset.adminAuth.token}}"},
                   {"name":"客户端 Bearer","headerName":"Authorization",
                    "headerValueTemplate":"Bearer {{asset.clientAuth.token}}"}
                 ],
                 "templateApis": [{"apiName":"登录","apiPath":"/login"}]}
                """);

        assertThrows(ServiceException.class, () -> codec.fromPack(missing));
        ServiceException emptyEx = assertThrows(ServiceException.class, () -> codec.fromPack(empty));
        assertTrue(emptyEx.getMessage().contains("至少 1 条"));
        TestProjectTemplate dual = codec.fromPack(two);
        assertTrue(dual.getAuthProfiles().contains("管理端 Bearer"));
        assertTrue(dual.getAuthProfiles().contains("客户端 Bearer"));
    }

    /**
     * 前提：templateAssets 条目只有 name、无 key。
     * 期望：fromPack 成功落库原文，parseParams 跳过该行。
     */
    @Test
    @Order(6)
    @DisplayName("templateAssets 缺 key 时 fromPack 成功且 parseParams 跳过")
    void templateAssets_missingKey_skippedOnParse() throws Exception {
        String json = """
                {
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

    /**
     * 前提：包内含 pluginId+mountJson 挂载数组，或省略该字段。
     * 期望：有则解析入库并可再解析；缺省时实体列为 [] 且摘要计数为 0。
     */
    @Test
    @Order(7)
    @DisplayName("templatePluginMounts 往返与缺省空数组")
    void pack_pluginMounts_roundTrip_andDefaultEmpty() throws Exception {
        String withMounts = """
                {
                  "templateName": "With Mounts",
                  %s,
                  "templateApis": [{"apiName":"登录","apiPath":"/login"}],
                  "templatePluginMounts": [
                    {"pluginId":"qualitest.sut-db-archive-point","mountJson":{"bindAlias":"demo"}}
                  ]
                }
                """.formatted(ONE_PROFILE);
        TestProjectTemplate entity = codec.fromPack(mapper.readTree(withMounts));
        assertTrue(entity.getTemplatePluginMounts().contains("bindAlias"));
        assertEquals(1, PrefabricatedTemplateExtrasSupport.parsePluginMounts(entity.getTemplatePluginMounts()).size());

        String noMounts = """
                {
                  "templateName": "No Mounts",
                  %s,
                  "templateApis": [{"apiName":"登录","apiPath":"/login"}]
                }
                """.formatted(ONE_PROFILE);
        TestProjectTemplate empty = codec.fromPack(mapper.readTree(noMounts));
        assertEquals("[]", empty.getTemplatePluginMounts());
        assertEquals(0, codec.summaryOf(empty).get("pluginMountCount"));
    }

}
