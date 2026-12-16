package com.qualitest.plugin.install;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.checksum.PluginChecksumFixtures;
import com.qualitest.plugin.config.PluginPaths;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.discovery.PluginDiscoveryService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.plugin.manifest.PluginManifestParser;
import com.qualitest.project.domain.TestPluginPackage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginPackageInstallService.installZip：解压后按包内 SHA256SUMS 核对每个文件摘要。
 *
 * 边界：缺少清单或摘要不符时拒绝安装，且不覆盖插件目录里已有的同 id 包；
 * 清单与文件一致时才复制到插件目录并调用登记。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginPackageInstallServiceTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginPackageInstallServiceTest {

    /** 样例包的插件 id，与夹具说明书中的 pluginId 相同 */
    private static final String PLUGIN_ID = PluginChecksumFixtures.DEMO_PLUGIN_ID;

    /** 登记服务替身，用来断言是否进入登记 */
    @Mock
    private PluginDiscoveryService discoveryService;
    /** 审计记录替身，安装流程仍会经过审计包装 */
    @Mock
    private PluginAuditRecorder auditRecorder;

    /** 每个用例独立的临时目录 */
    @TempDir
    Path tempDir;

    /**
     * 前提：zip 含合法说明书与匹配的 SHA256SUMS。
     * 期望：解压到插件目录，并调用登记。
     */
    @Test
    @Order(1)
    @DisplayName("清单一致时装包成功")
    void installZip_matchingSumsInstalls() throws Exception {
        Path pluginRoot = tempDir.resolve("plugins");
        PluginPackageInstallService service = newService(pluginRoot);
        Path staging = PluginChecksumFixtures.writeDemoPackage(tempDir.resolve("staging-ok"), true);
        when(discoveryService.registerPackageDir(any(), any())).thenReturn(pkgRow());

        Map<String, Object> result = service.installZip(zipOf(staging, "demo.zip"));

        assertEquals(PLUGIN_ID, result.get("pluginId"));
        assertTrue(Files.isRegularFile(pluginRoot.resolve(PLUGIN_ID).resolve("qualitest.plugin.jsonc")));
        verify(discoveryService).registerPackageDir(any(), any(PluginManifest.class));
    }

    /**
     * 前提：zip 有说明书但没有 SHA256SUMS；插件目录里已有同 id 旧包。
     * 期望：拒装，旧包内容保持不变，不调用登记。
     */
    @Test
    @Order(2)
    @DisplayName("缺少清单时拒装且不覆盖旧包")
    void installZip_missingSumsKeepsExisting() throws Exception {
        Path pluginRoot = tempDir.resolve("plugins");
        Path existing = pluginRoot.resolve(PLUGIN_ID);
        Files.createDirectories(existing);
        Files.writeString(existing.resolve("keep.txt"), "old", StandardCharsets.UTF_8);
        PluginPackageInstallService service = newService(pluginRoot);
        Path staging = PluginChecksumFixtures.writeDemoPackage(tempDir.resolve("staging-nosums"), false);

        PluginException ex = assertThrows(PluginException.class,
                () -> service.installZip(zipOf(staging, "demo.zip")));

        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        assertEquals("old", Files.readString(existing.resolve("keep.txt")));
        assertFalse(Files.exists(existing.resolve("qualitest.plugin.jsonc")));
        verify(discoveryService, never()).registerPackageDir(any(), any());
    }

    /**
     * 前提：zip 带 SHA256SUMS，但说明书在打包后被改过。
     * 期望：PACKAGE_CHECKSUM_INVALID，不落盘。
     */
    @Test
    @Order(3)
    @DisplayName("摘要不匹配时拒装")
    void installZip_mismatchRejected() throws Exception {
        Path pluginRoot = tempDir.resolve("plugins");
        PluginPackageInstallService service = newService(pluginRoot);
        Path staging = PluginChecksumFixtures.writeDemoPackage(tempDir.resolve("staging-bad"), true);
        Files.writeString(staging.resolve("qualitest.plugin.jsonc"),
                PluginChecksumFixtures.demoManifestJson() + "\n", StandardCharsets.UTF_8);

        PluginException ex = assertThrows(PluginException.class,
                () -> service.installZip(zipOf(staging, "demo.zip")));

        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        assertFalse(Files.exists(pluginRoot.resolve(PLUGIN_ID)));
        verify(discoveryService, never()).registerPackageDir(any(), any());
    }

    /**
     * 构造安装服务：插件目录指向测试临时路径，说明书解析用真实解析器，登记与审计用替身。
     *
     * @param pluginRoot 本用例使用的插件根目录
     * @return 可直接调用 installZip 的安装服务
     */
    private PluginPackageInstallService newService(Path pluginRoot) {
        PluginProperties props = new PluginProperties();
        props.setDiscoveryDirs(List.of(pluginRoot.toString()));
        return new PluginPackageInstallService(
                new PluginPaths(props),
                new PluginManifestParser(),
                discoveryService,
                auditRecorder);
    }

    /**
     * 构造登记成功后返回的包行，供安装成功用例使用。
     *
     * @return 带样例插件 id 的登记行
     */
    private static TestPluginPackage pkgRow() {
        return TestPluginPackage.builder()
                .testPluginPackageId(1L)
                .pluginId(PLUGIN_ID)
                .version("0.1.0")
                .displayName("校验样例")
                .contentHash("abc")
                .build();
    }

    /**
     * 把目录打成 zip 字节，再包装成上传文件。
     *
     * @param dir      待打包的目录
     * @param filename 上传文件名，须以 .zip 结尾
     * @return 表单字段名为 file 的上传对象
     */
    private static MockMultipartFile zipOf(Path dir, String filename) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos);
             var walk = Files.walk(dir)) {
            Path base = dir.toAbsolutePath().normalize();
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String rel = base.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(rel));
                zos.write(Files.readAllBytes(file));
                zos.closeEntry();
            }
        }
        return new MockMultipartFile("file", filename, "application/zip", bos.toByteArray());
    }
}
