package com.qualitest.plugin.config;

import com.qualitest.plugin.PluginException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginPaths：唯一插件目录解析与包内路径穿越防护。
 * 边界：相对路径相对 user.dir；空白或未配置回退 plugins；只取第一项非空；.. 跳出拒绝。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginPathsTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginPathsTest {

    private static PluginPaths pathsOf(String... dirs) {
        PluginProperties props = new PluginProperties();
        props.setDiscoveryDirs(new ArrayList<>(Arrays.asList(dirs)));
        return new PluginPaths(props);
    }

    /**
     * 前提：discovery-dirs 为相对路径 plugins。
     * 期望：解析为 user.dir/plugins 的规范化绝对路径。
     */
    @Test
    @Order(1)
    @DisplayName("相对路径相对工作目录解析")
    void resolve_relativeAgainstUserDir() {
        Path root = pathsOf("plugins").resolvePluginRoot();
        assertEquals(Path.of("plugins").toAbsolutePath().normalize(), root);
        assertTrue(root.isAbsolute());
    }

    /**
     * 前提：discovery-dirs 为空列表，或只有空白项。
     * 期望：回退默认相对目录 plugins。
     */
    @Test
    @Order(2)
    @DisplayName("未配置或空白回退默认 plugins")
    void resolve_blankFallsBackToDefault() {
        Path expected = Path.of(PluginProperties.DEFAULT_PLUGIN_DIR).toAbsolutePath().normalize();
        assertEquals(expected, pathsOf().resolvePluginRoot());
        assertEquals(expected, pathsOf("  ").resolvePluginRoot());
    }

    /**
     * 前提：配置了绝对路径，后面还有第二项。
     * 期望：只取第一项，规范化后等于该绝对路径。
     */
    @Test
    @Order(3)
    @DisplayName("只取第一项绝对路径")
    void resolve_firstAbsoluteKept() {
        Path abs = Path.of(System.getProperty("java.io.tmpdir"), "qt-plugin-root").toAbsolutePath().normalize();
        assertEquals(abs, pathsOf(abs.toString(), "other").resolvePluginRoot());
    }

    /**
     * 前提：插件 id 或包内相对路径含 ..。
     * 期望：抛出插件异常；正常路径落在包文件夹内。
     */
    @Test
    @Order(4)
    @DisplayName("包目录与包内文件拒绝路径穿越")
    void resolvePackage_rejectsTraversal() {
        PluginPaths paths = pathsOf("plugins");
        Path pkg = paths.resolvePackageDir("qualitest.x");
        assertEquals(paths.resolvePluginRoot().resolve("qualitest.x"), pkg);
        assertEquals(pkg.resolve("ui/a.js"), paths.resolvePackageFile("qualitest.x", "ui/a.js"));
        assertThrows(PluginException.class, () -> paths.resolvePackageDir("../x"));
        assertThrows(PluginException.class, () -> paths.resolvePackageFile("qualitest.x", "../../etc/passwd"));
        assertThrows(PluginException.class, () -> paths.resolvePackageDir(" "));
    }
}
