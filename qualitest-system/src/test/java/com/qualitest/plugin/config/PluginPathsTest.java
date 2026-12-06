package com.qualitest.plugin.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginPaths.resolveInstallRoot：相对/绝对/空白默认。
 * 边界：相对路径相对 user.dir；空白回退 plugins。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginPathsTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginPathsTest {

    /**
     * 前提：install-dir 为相对路径 plugins。
     * 期望：解析为 user.dir/plugins 的规范化绝对路径。
     */
    @Test
    @Order(1)
    @DisplayName("相对路径相对工作目录解析")
    void resolve_relativeAgainstUserDir() {
        PluginProperties props = new PluginProperties();
        props.setInstallDir("plugins");
        PluginPaths paths = new PluginPaths(props);

        Path root = paths.resolveInstallRoot();
        Path expected = Path.of("plugins").toAbsolutePath().normalize();
        assertEquals(expected, root);
        assertTrue(root.isAbsolute());
    }

    /**
     * 前提：install-dir 为空。
     * 期望：回退默认相对目录 plugins。
     */
    @Test
    @Order(2)
    @DisplayName("空白配置回退默认 plugins")
    void resolve_blankFallsBackToDefault() {
        PluginProperties props = new PluginProperties();
        props.setInstallDir("  ");
        PluginPaths paths = new PluginPaths(props);

        assertEquals(
                Path.of(PluginProperties.DEFAULT_INSTALL_DIR).toAbsolutePath().normalize(),
                paths.resolveInstallRoot());
    }

    /**
     * 前提：install-dir 为绝对路径。
     * 期望：规范化后等于该绝对路径。
     */
    @Test
    @Order(3)
    @DisplayName("绝对路径原样规范化")
    void resolve_absoluteKept() {
        Path abs = Path.of(System.getProperty("java.io.tmpdir"), "qt-plugin-root").toAbsolutePath().normalize();
        PluginProperties props = new PluginProperties();
        props.setInstallDir(abs.toString());
        PluginPaths paths = new PluginPaths(props);

        assertEquals(abs, paths.resolveInstallRoot());
    }
}
