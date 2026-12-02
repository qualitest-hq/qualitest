package com.qualitest.plugin.manifest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测说明书 palette.nodes 解析：只认 argsSchema，configSchema 不再当别名。
 */
class PluginPaletteSupportTest {

    /**
     * 前提：一项写 argsSchema，另一项只写 configSchema。
     * 期望：只有 argsSchema 生效；configSchema 不被当作 argsSchema。
     */
    @Test
    @DisplayName("解析 argsSchema，configSchema 不再回退")
    void listNodes_readsArgsSchemaOnly() {
        PluginManifest manifest = PluginManifest.builder()
                .pluginId("qualitest.demo")
                .ui(Map.of(
                        "palette", Map.of(
                                "nodes", List.of(
                                        Map.of(
                                                "id", "a1",
                                                "label", "A",
                                                "capability", "cap.a",
                                                "argsSchema", Map.of("type", "object")
                                        ),
                                        Map.of(
                                                "id", "b1",
                                                "label", "B",
                                                "capability", "cap.b",
                                                "configSchema", Map.of(
                                                        "type", "object",
                                                        "required", List.of("x")
                                                )
                                        )
                                )
                        )
                ))
                .build();

        List<PluginPaletteNode> nodes = PluginPaletteSupport.listNodes(manifest);
        assertEquals(2, nodes.size());
        assertTrue(nodes.get(0).hasArgsSchema());
        assertEquals("object", nodes.get(0).getArgsSchema().get("type"));
        assertFalse(nodes.get(1).hasArgsSchema());
        assertTrue(nodes.get(1).getArgsSchema().isEmpty());

        PluginPaletteNode found = PluginPaletteSupport.findByContributionId(manifest, "b1");
        assertNotNull(found);
        assertEquals("cap.b", found.getCapability());
    }

    /**
     * 前提：说明书无 palette。
     * 期望：列表为空；按 id 查找为 null。
     */
    @Test
    @DisplayName("无 palette 返回空")
    void listNodes_emptyWithoutPalette() {
        assertTrue(PluginPaletteSupport.listNodes(PluginManifest.builder().pluginId("x").build()).isEmpty());
        assertFalse(PluginPaletteSupport.findByContributionId(
                PluginManifest.builder().pluginId("x").build(), "a") != null);
    }
}
