package com.qualitest.plugin.checksum;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginSha256SumsVerifier：读取包根 SHA256SUMS，重算各文件摘要并与清单比较。
 *
 * 边界：清单与文件一致时通过；缺少清单、改文件未改清单、包内多出未列入文件、
 * 清单指向不存在的文件、清单路径跳出包根时，均抛出插件包校验失败。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginSha256SumsVerifierTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginSha256SumsVerifierTest {

    /** 每个用例独立的临时目录 */
    @TempDir
    Path tempDir;

    /**
     * 前提：包内有说明书与 ui 文件，SHA256SUMS 与文件摘要一致。
     * 期望：校验通过，不抛异常。
     */
    @Test
    @Order(1)
    @DisplayName("清单与包内文件一致时通过")
    void verify_matchingSumsPasses() throws Exception {
        Path root = writeSamplePackage(tempDir.resolve("ok"));
        PluginChecksumFixtures.writeSums(root);

        assertDoesNotThrow(() -> PluginSha256SumsVerifier.verify(root));
    }

    /**
     * 前提：包内有说明书，但没有 SHA256SUMS。
     * 期望：PACKAGE_CHECKSUM_INVALID。
     */
    @Test
    @Order(2)
    @DisplayName("缺少清单时拒绝")
    void verify_missingSumsRejected() throws Exception {
        Path root = writeSamplePackage(tempDir.resolve("no-sums"));

        PluginException ex = assertThrows(PluginException.class, () -> PluginSha256SumsVerifier.verify(root));
        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("SHA256SUMS"));
    }

    /**
     * 前提：清单写好后改了说明书内容，未更新摘要。
     * 期望：PACKAGE_CHECKSUM_INVALID，提示摘要不匹配。
     */
    @Test
    @Order(3)
    @DisplayName("文件被改且清单未改时拒绝")
    void verify_tamperedFileRejected() throws Exception {
        Path root = writeSamplePackage(tempDir.resolve("tamper"));
        PluginChecksumFixtures.writeSums(root);
        Files.writeString(root.resolve("qualitest.plugin.jsonc"), "{\"pluginId\":\"x\"}", StandardCharsets.UTF_8);

        PluginException ex = assertThrows(PluginException.class, () -> PluginSha256SumsVerifier.verify(root));
        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("不匹配"));
    }

    /**
     * 前提：清单只列了说明书，包内还有未列入的 ui 文件。
     * 期望：PACKAGE_CHECKSUM_INVALID。
     */
    @Test
    @Order(4)
    @DisplayName("包内多出未列入文件时拒绝")
    void verify_unlistedFileRejected() throws Exception {
        Path root = writeSamplePackage(tempDir.resolve("extra"));
        String hash = PluginChecksumFixtures.sha256Hex(root.resolve("qualitest.plugin.jsonc"));
        Files.writeString(root.resolve(PluginSha256SumsVerifier.SUMS_FILE),
                hash + "  qualitest.plugin.jsonc\n", StandardCharsets.UTF_8);

        PluginException ex = assertThrows(PluginException.class, () -> PluginSha256SumsVerifier.verify(root));
        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("未列入"));
    }

    /**
     * 前提：清单列出了包内不存在的文件。
     * 期望：PACKAGE_CHECKSUM_INVALID。
     */
    @Test
    @Order(5)
    @DisplayName("清单指向缺失文件时拒绝")
    void verify_listedMissingFileRejected() throws Exception {
        Path root = writeSamplePackage(tempDir.resolve("missing"));
        PluginChecksumFixtures.writeSums(root);
        Files.writeString(root.resolve(PluginSha256SumsVerifier.SUMS_FILE),
                Files.readString(root.resolve(PluginSha256SumsVerifier.SUMS_FILE))
                        + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  cli/sdap\n",
                StandardCharsets.UTF_8);

        PluginException ex = assertThrows(PluginException.class, () -> PluginSha256SumsVerifier.verify(root));
        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("不存在"));
    }

    /**
     * 前提：清单路径含 .. 试图指向包外。
     * 期望：PACKAGE_CHECKSUM_INVALID。
     */
    @Test
    @Order(6)
    @DisplayName("清单路径越界时拒绝")
    void verify_pathEscapeRejected() throws Exception {
        Path root = writeSamplePackage(tempDir.resolve("escape"));
        PluginChecksumFixtures.writeSums(root);
        Files.writeString(root.resolve(PluginSha256SumsVerifier.SUMS_FILE),
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  ../secret.txt\n",
                StandardCharsets.UTF_8);

        PluginException ex = assertThrows(PluginException.class, () -> PluginSha256SumsVerifier.verify(root));
        assertEquals(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, ex.getErrorCode());
    }

    /**
     * 写出校验器用的最小插件包：一份说明书和 ui 目录下的一个文件。
     *
     * @param root 包根目录
     * @return 传入的包根目录
     */
    private static Path writeSamplePackage(Path root) throws IOException {
        Files.createDirectories(root.resolve("ui"));
        Files.writeString(root.resolve("qualitest.plugin.jsonc"), "{\"pluginId\":\"demo\"}", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("ui").resolve("panel.js"), "export default {}", StandardCharsets.UTF_8);
        return root;
    }
}
