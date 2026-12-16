package com.qualitest.plugin.install;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.config.PluginPaths;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.push.SutPushService;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginPackageUninstallService.uninstall：CLI 卸载、库残留清理、删插件目录中包文件夹的编排。
 *
 * 边界：未登记抛 PACKAGE_NOT_FOUND；CLI 失败不阻断质衡侧清理；同目录其它包不动。
 * 审计落库入口在本测试中用 mock 注入，卸包流程本身不依赖真实写库。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginPackageUninstallServiceTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginPackageUninstallServiceTest {

    @Mock
    private PluginEnableService enableService;
    @Mock
    private SutPushService sutPushService;
    @Mock
    private ITestProjectEnvService envService;
    @Mock
    private ITestProjectService projectService;
    @Mock
    private PluginResidueCleaner residueCleaner;
    @Mock
    private PluginAuditRecorder auditRecorder;

    @TempDir
    Path tempDir;

    private PluginPackageUninstallService newService(Path installRoot) {
        PluginProperties props = new PluginProperties();
        props.setDiscoveryDirs(List.of(installRoot.toString()));
        return new PluginPackageUninstallService(new PluginPaths(props),
                enableService, sutPushService, envService, projectService, residueCleaner, auditRecorder);
    }

    private static TestPluginPackage pkg(String pluginId) {
        return TestPluginPackage.builder()
                .testPluginPackageId(1L)
                .pluginId(pluginId)
                .version("1.0.0")
                .manifestJson("{}")
                .delStatus(0)
                .build();
    }

    /**
     * 前提：登记包存在；插件目录里有本包与另一个包；未勾选 CLI；清理返回计数。
     * 期望：调 purge；删本包文件夹、另一个包不动；不调 pushUninstall；结果带清理计数。
     */
    @Test
    @Order(1)
    @DisplayName("卸包：清库残留并删插件目录中的包文件夹")
    void uninstall_purgesAndRemovesPackageDir() throws Exception {
        String pluginId = "qualitest.demo";
        Path installRoot = tempDir.resolve("plugins");
        Path pkgDir = installRoot.resolve(pluginId);
        Files.createDirectories(pkgDir);
        Files.writeString(pkgDir.resolve("qualitest.plugin.jsonc"), "{}");
        Path sibling = installRoot.resolve("qualitest.other");
        Files.createDirectories(sibling);
        Files.writeString(sibling.resolve("qualitest.plugin.jsonc"), "{}");

        when(enableService.requireLivePackage(pluginId)).thenReturn(pkg(pluginId));
        when(enableService.parseManifest(any())).thenThrow(new PluginException(PluginErrorCode.MANIFEST_INVALID, "bad"));
        when(residueCleaner.purge(any(), anyBoolean()))
                .thenReturn(new PluginResidueCleaner.PurgeResult(1, 1, 0, 1, 2));

        Map<String, Object> result = newService(installRoot).uninstall(pluginId, List.of());

        assertEquals(pluginId, result.get("pluginId"));
        assertEquals(1, result.get("flowsTouched"));
        assertEquals(2, result.get("deletedBindings"));
        assertEquals(true, result.get("removedInstallDir"));
        assertFalse(Files.exists(pkgDir));
        assertTrue(Files.isRegularFile(sibling.resolve("qualitest.plugin.jsonc")));
        verify(residueCleaner).purge(any(), eq(false));
        verify(sutPushService, never()).pushUninstall(any(), any());
    }

    /**
     * 前提：登记表查不到包。
     * 期望：PACKAGE_NOT_FOUND，不做任何清理。
     */
    @Test
    @Order(2)
    @DisplayName("未登记 → PACKAGE_NOT_FOUND")
    void uninstall_missingPackage() {
        when(enableService.requireLivePackage("qualitest.missing"))
                .thenThrow(new PluginException(PluginErrorCode.PACKAGE_NOT_FOUND, "插件未登记"));
        PluginPackageUninstallService service = newService(tempDir.resolve("plugins"));
        PluginException ex = assertThrows(PluginException.class,
                () -> service.uninstall("qualitest.missing", List.of()));
        assertEquals(PluginErrorCode.PACKAGE_NOT_FOUND, ex.getErrorCode());
        verify(residueCleaner, never()).purge(any(), anyBoolean());
    }

    /**
     * 前提：勾选环境卸 CLI，代理调用抛错；插件目录下无该包。
     * 期望：结果含 cliUninstallFailed，仍调 purge；removedInstallDir=false。
     */
    @Test
    @Order(3)
    @DisplayName("CLI 失败不阻断质衡侧清理")
    void uninstall_cliFailureStillPurges() throws Exception {
        String pluginId = "qualitest.cli";
        when(enableService.requireLivePackage(pluginId)).thenReturn(pkg(pluginId));
        when(enableService.parseManifest(any())).thenThrow(new PluginException(PluginErrorCode.MANIFEST_INVALID, "bad"));
        when(residueCleaner.purge(any(), anyBoolean()))
                .thenReturn(new PluginResidueCleaner.PurgeResult(0, 0, 0, 0, 0));
        doThrow(new PluginException(PluginErrorCode.CLI_UNREACHABLE, "down"))
                .when(sutPushService).pushUninstall(9L, pluginId);

        Map<String, Object> result = newService(tempDir.resolve("plugins2")).uninstall(pluginId, List.of(9L));

        assertEquals(false, result.get("removedInstallDir"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> failed = (List<Map<String, Object>>) result.get("cliUninstallFailed");
        assertEquals(1, failed.size());
        assertEquals("9", failed.get(0).get("envId"));
        verify(residueCleaner).purge(any(), anyBoolean());
    }
}
