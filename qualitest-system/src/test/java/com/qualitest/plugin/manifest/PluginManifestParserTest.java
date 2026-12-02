package com.qualitest.plugin.manifest;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.PluginHostVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 说明书解析单测：去掉注释后的 JSONC、身份字段、hostVersion、字段合法性；不访问数据库。
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginManifestParserTest {

    private final PluginManifestParser parser = new PluginManifestParser();

    /**
     * 合法说明书含 runtime.cli、hooks.invoke、uiSlots、hostVersion 简写时应解析出身份与 CLI。
     */
    @Test
    @Order(1)
    @DisplayName("解析含注释的说明书")
    void parse_jsoncWithComments() {
        String jsonc = """
                {
                  // sample
                  "pluginId": "qualitest.sut-db-archive-point",
                  "pluginVersion": "0.1.0",
                  "hostVersion": 1,
                  "displayName": "存档点",
                  "capabilities": [
                    { "name": "archive.create", "effect": "write" }
                  ],
                  "hooks": [
                    { "name": "onCheckpoint", "order": 100, "invoke": ["archive.create"] }
                  ],
                  "uiSlots": ["flow.badge.db-archive-point"],
                  "runtime": {
                    "cli": { "bin": "sdap", "pingArgs": ["ping"] }
                  }
                }
                """;
        PluginManifest m = parser.parse(jsonc);
        assertEquals("qualitest.sut-db-archive-point", m.getPluginId());
        assertEquals("0.1.0", m.getPluginVersion());
        assertEquals(1, m.getHostVersion().getMin());
        assertEquals(1, m.getHostVersion().getMax());
        assertEquals(1, m.getCapabilities().size());
        assertNull(m.getCapabilities().get(0).getGate());
        assertEquals("sdap", m.getRuntime().getCli().getBin());
        assertEquals(List.of("flow.badge.db-archive-point"), m.getUiSlots());
        assertEquals(List.of("archive.create"), m.getHooks().get(0).getInvoke());
        assertTrue(m.hasCliRuntime());
        PluginHostVersion.requireCompatible(m);
    }

    /**
     * hook 的 invoke 引用了本包未声明的能力名时应拒绝解析。
     */
    @Test
    @Order(2)
    @DisplayName("hook 必须引用本包能力")
    void parse_rejectsForeignHookInvoke() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": 1,
                  "displayName": "x",
                  "capabilities": [{ "name": "a", "effect": "read" }],
                  "hooks": [{ "name": "onCheckpoint", "invoke": ["b"] }],
                  "runtime": {
                    "cli": { "bin": "x", "pingArgs": ["ping"] }
                  }
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertTrue(ex.getMessage().contains("hook invoke"));
    }

    /**
     * 声明了能力却缺少 runtime.cli.bin 时应拒绝解析。
     */
    @Test
    @Order(3)
    @DisplayName("有能力时须 runtime.cli.bin")
    void parse_requiresRuntimeCli() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": 1,
                  "displayName": "x",
                  "capabilities": [{ "name": "a", "effect": "read" }],
                  "runtime": {}
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertTrue(ex.getMessage().contains("runtime.cli.bin"));
    }

    @Test
    @Order(4)
    @DisplayName("hostVersion 对象形：仅 min 表示无上界")
    void parse_hostVersionObjectMinOnly() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": { "min": 1 },
                  "displayName": "x",
                  "capabilities": []
                }
                """;
        PluginManifest m = parser.parse(json);
        assertEquals(1, m.getHostVersion().getMin());
        assertNull(m.getHostVersion().getMax());
        PluginHostVersion.requireCompatible(m);
    }

    @Test
    @Order(5)
    @DisplayName("hostVersion 缺 min 非法")
    void parse_hostVersionMissingMin() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": { "max": 1 },
                  "displayName": "x",
                  "capabilities": []
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertEquals(PluginErrorCode.MANIFEST_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("hostVersion.min"));
    }

    @Test
    @Order(6)
    @DisplayName("hostVersion max < min 非法")
    void parse_hostVersionMaxLessThanMin() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": { "min": 2, "max": 1 },
                  "displayName": "x",
                  "capabilities": []
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertEquals(PluginErrorCode.MANIFEST_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("max"));
    }

    @Test
    @Order(7)
    @DisplayName("声明 max 低于 CURRENT → HOST_VERSION_MISMATCH")
    void requireCompatible_rejectsWhenCurrentAboveMax() {
        // 绕过解析器直接构造 max < CURRENT（解析器不允许 max<min，但允许测判定式）
        PluginManifest.HostVersionSpec cappedBelowCurrent = PluginManifest.HostVersionSpec.builder()
                .min(1)
                .max(PluginHostVersion.CURRENT - 1)
                .build();
        PluginException ex = assertThrows(PluginException.class,
                () -> PluginHostVersion.requireCompatible(cappedBelowCurrent));
        assertEquals(PluginErrorCode.HOST_VERSION_MISMATCH, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("CURRENT=" + PluginHostVersion.CURRENT));
    }

    @Test
    @Order(8)
    @DisplayName("CURRENT 低于声明 min → HOST_VERSION_MISMATCH")
    void requireCompatible_rejectsWhenCurrentBelowMin() {
        PluginManifest.HostVersionSpec futureOnly = PluginManifest.HostVersionSpec.builder()
                .min(PluginHostVersion.CURRENT + 1)
                .build();
        PluginException ex = assertThrows(PluginException.class,
                () -> PluginHostVersion.requireCompatible(futureOnly));
        assertEquals(PluginErrorCode.HOST_VERSION_MISMATCH, ex.getErrorCode());
    }

    @Test
    @Order(9)
    @DisplayName("旧键 id/version 不再接受")
    void parse_rejectsLegacyIdVersionKeys() {
        String json = """
                {
                  "id": "qualitest.x",
                  "version": "1.0.0",
                  "hostVersion": 1,
                  "displayName": "x",
                  "capabilities": []
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertTrue(ex.getMessage().contains("pluginId"));
    }

    /**
     * 前提：说明书含顶层 requires；期望：MANIFEST_INVALID，禁止插件间依赖。
     */
    @Test
    @Order(10)
    @DisplayName("拒收 requires")
    void parse_rejectsRequires() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": 1,
                  "displayName": "x",
                  "capabilities": [],
                  "requires": ["qualitest.other"]
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertEquals(PluginErrorCode.MANIFEST_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("requires"));
    }

    /**
     * 前提：projectMount 含 inheritFrom；期望：MANIFEST_INVALID，挂载须本包自声明。
     */
    @Test
    @Order(11)
    @DisplayName("拒收 projectMount.inheritFrom")
    void parse_rejectsInheritFrom() {
        String json = """
                {
                  "pluginId": "qualitest.x",
                  "pluginVersion": "1.0.0",
                  "hostVersion": 1,
                  "displayName": "x",
                  "capabilities": [],
                  "projectMount": {
                    "inheritFrom": "qualitest.other"
                  }
                }
                """;
        PluginException ex = assertThrows(PluginException.class, () -> parser.parse(json));
        assertEquals(PluginErrorCode.MANIFEST_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("inheritFrom"));
    }
}
