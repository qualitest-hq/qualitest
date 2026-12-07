package com.qualitest.plugin.manifest;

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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测说明书 palette.nodes 解析：只认 argsSchema；capability 须属于本包；无可用 schema 即无参步骤。
 *
 * 边界：configSchema 不当别名；capability 不在 capabilities 列表的步骤被跳过；
 * hasArgsSchema = 有非空 type 或非空 properties。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginPaletteSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginPaletteSupportTest {

    /**
     * 前提：一项写 argsSchema，另一项只写 configSchema；两项 capability 都属于本包。
     * 期望：只有 argsSchema 生效；configSchema 不被当作 argsSchema。
     */
    @Test
    @Order(1)
    @DisplayName("解析 argsSchema，configSchema 不再回退")
    void listNodes_readsArgsSchemaOnly() {
        PluginManifest manifest = manifest(List.of("cap.a", "cap.b"), List.of(
                Map.of("id", "a1", "label", "A", "capability", "cap.a",
                        "argsSchema", Map.of("type", "object")),
                Map.of("id", "b1", "label", "B", "capability", "cap.b",
                        "configSchema", Map.of("type", "object", "required", List.of("x")))));

        List<PluginPaletteNode> nodes = PluginPaletteSupport.listNodes(manifest);
        assertEquals(2, nodes.size());
        assertTrue(nodes.get(0).hasArgsSchema());
        assertEquals("object", nodes.get(0).getArgsSchema().get("type"));
        assertFalse(nodes.get(1).hasArgsSchema());
        assertTrue(nodes.get(1).getArgsSchema().isEmpty());

        PluginPaletteNode found = PluginPaletteSupport.findByPaletteNodeId(manifest, "b1");
        assertNotNull(found);
        assertEquals("cap.b", found.getCapability());
    }

    /**
     * 前提：说明书无 palette。
     * 期望：列表为空；按 id 查找为 null。
     */
    @Test
    @Order(2)
    @DisplayName("无 palette 返回空")
    void listNodes_emptyWithoutPalette() {
        assertTrue(PluginPaletteSupport.listNodes(PluginManifest.builder().pluginId("x").build()).isEmpty());
        assertNull(PluginPaletteSupport.findByPaletteNodeId(PluginManifest.builder().pluginId("x").build(), "a"));
    }

    /**
     * 前提：一项 capability 属于本包，另一项指向本包未声明的能力。
     * 期望：只保留前者；后者按 id 查不到。
     */
    @Test
    @Order(3)
    @DisplayName("capability 不属于本包的步骤被跳过")
    void listNodes_skipsForeignCapability() {
        PluginManifest manifest = manifest(List.of("cap.a"), List.of(
                Map.of("id", "a1", "capability", "cap.a"),
                Map.of("id", "x1", "capability", "other.cap")));

        List<PluginPaletteNode> nodes = PluginPaletteSupport.listNodes(manifest);
        assertEquals(1, nodes.size());
        assertEquals("a1", nodes.get(0).getId());
        assertEquals("a1", nodes.get(0).getLabel());
        assertNull(PluginPaletteSupport.findByPaletteNodeId(manifest, "x1"));
    }

    /**
     * 前提：argsSchema 分别为 {type:object}、{properties:{x:…}}、{properties:{}}、{description:…}。
     * 期望：前两者有 schema；后两者视为无参步骤。
     */
    @Test
    @Order(4)
    @DisplayName("hasArgsSchema：type 或非空 properties")
    void hasArgsSchema_rule() {
        assertTrue(node(Map.of("type", "object")).hasArgsSchema());
        assertTrue(node(Map.of("properties", Map.of("x", Map.of("type", "string")))).hasArgsSchema());
        assertFalse(node(Map.of("properties", Map.of())).hasArgsSchema());
        assertFalse(node(Map.of("description", "无参")).hasArgsSchema());
        assertFalse(node(null).hasArgsSchema());
    }

    private static PluginPaletteNode node(Map<String, Object> schema) {
        return PluginPaletteNode.builder().id("n").label("n").capability("c").argsSchema(schema).build();
    }

    private static PluginManifest manifest(List<String> caps, List<Map<String, Object>> nodes) {
        return PluginManifest.builder()
                .pluginId("qualitest.demo")
                .capabilities(caps.stream()
                        .map(c -> PluginManifest.Capability.builder().name(c).effect("read").build())
                        .toList())
                .ui(Map.of("palette", Map.of("nodes", nodes)))
                .build();
    }
}
