package com.qualitest.plugin.discovery;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.checksum.PluginChecksumFixtures;
import com.qualitest.plugin.config.PluginPaths;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.manifest.PluginManifestParser;
import com.qualitest.project.service.ITestPluginPackageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginDiscoveryService 发现登记：扫描插件目录时按各包内 SHA256SUMS 核对文件摘要。
 *
 * 边界：目录缺少清单则拒绝登记且不写库；清单与文件一致时插入登记行。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginDiscoveryServiceChecksumTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginDiscoveryServiceChecksumTest {

    /** 登记表服务替身，用来断言是否插入 */
    @Mock
    private ITestPluginPackageService packageService;
    /** 审计记录替身，发现流程仍会经过审计包装 */
    @Mock
    private PluginAuditRecorder auditRecorder;

    /** 每个用例独立的临时目录 */
    @TempDir
    Path tempDir;

    /**
     * 前提：插件目录中的包带匹配的 SHA256SUMS，登记表尚无该 pluginId。
     * 期望：发现更新 1 条，并插入登记。
     */
    @Test
    @Order(1)
    @DisplayName("清单一致时发现登记成功")
    void discover_matchingSumsRegisters() throws Exception {
        Path pluginRoot = tempDir.resolve("plugins");
        Path pkg = pluginRoot.resolve(PluginChecksumFixtures.DEMO_PLUGIN_ID);
        PluginChecksumFixtures.writeDemoPackage(pkg, true);
        when(packageService.selectTestPluginPackageList(any())).thenReturn(List.of());
        PluginDiscoveryService service = newService(pluginRoot);

        int updated = service.discoverAndRegister();

        assertEquals(1, updated);
        verify(packageService).insertTestPluginPackage(any());
    }

    /**
     * 前提：插件目录中的包有说明书但没有 SHA256SUMS。
     * 期望：PACKAGE_CHECKSUM_INVALID，不写登记表。
     */
    @Test
    @Order(2)
    @DisplayName("发现扫描缺少清单时拒绝登记")
    void discover_missingSumsRejected() throws Exception {
        Path pluginRoot = tempDir.resolve("plugins");
        PluginChecksumFixtures.writeDemoPackage(pluginRoot.resolve(PluginChecksumFixtures.DEMO_PLUGIN_ID), false);
        PluginDiscoveryService service = newService(pluginRoot);

        PluginException ex = assertThrows(PluginException.class, service::discoverAndRegister);

        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        verify(packageService, never()).insertTestPluginPackage(any());
    }

    /**
     * 构造发现服务：插件目录指向测试临时路径，说明书解析用真实解析器，登记表与审计用替身。
     *
     * @param pluginRoot 本用例使用的插件根目录
     * @return 可直接调用 discoverAndRegister 的发现服务
     */
    private PluginDiscoveryService newService(Path pluginRoot) {
        PluginProperties props = new PluginProperties();
        props.setDiscoveryDirs(List.of(pluginRoot.toString()));
        return new PluginDiscoveryService(
                new PluginManifestParser(),
                packageService,
                new PluginPaths(props),
                auditRecorder);
    }
}
