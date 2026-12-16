package com.qualitest.plugin.checksum;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.stream.Stream;

/**
 * 装包校验相关单测共用夹具。
 * 提供样例插件 id、最小合法说明书、写出包目录，以及按当前文件生成 SHA256SUMS。
 */
public final class PluginChecksumFixtures {

    /** 校验样例插件 id，装包测试与发现测试使用同一值 */
    public static final String DEMO_PLUGIN_ID = "qualitest.demo-checksum";

    private PluginChecksumFixtures() {
    }

    /**
     * 返回最小合法说明书文本。
     * 含 pluginId、pluginVersion、hostVersion、displayName，能力列表为空。
     *
     * @return 说明书 JSON 文本
     */
    public static String demoManifestJson() {
        return """
                {
                  "pluginId": "qualitest.demo-checksum",
                  "pluginVersion": "0.1.0",
                  "hostVersion": { "min": 1 },
                  "displayName": "校验样例",
                  "capabilities": []
                }
                """;
    }

    /**
     * 在指定目录写出带说明书的样例包。
     *
     * @param root     包根目录
     * @param withSums 为 true 时按当前文件内容生成 SHA256SUMS
     * @return 传入的包根目录
     */
    public static Path writeDemoPackage(Path root, boolean withSums) throws Exception {
        Files.createDirectories(root);
        Files.writeString(root.resolve("qualitest.plugin.jsonc"), demoManifestJson(), StandardCharsets.UTF_8);
        if (withSums) {
            writeSums(root);
        }
        return root;
    }

    /**
     * 按包内现有常规文件生成 SHA256SUMS。
     * 每行写成「小写摘要、两个空格、相对路径」；清单文件自身不写入清单。
     *
     * @param root 包根目录
     */
    public static void writeSums(Path root) throws Exception {
        StringBuilder sb = new StringBuilder();
        Path base = root.toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile)
                    .map(p -> base.relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/'))
                    .filter(rel -> !PluginSha256SumsVerifier.SUMS_FILE.equals(rel))
                    .sorted()
                    .forEach(rel -> {
                        try {
                            sb.append(sha256Hex(root.resolve(rel))).append("  ").append(rel).append('\n');
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
        }
        Files.writeString(root.resolve(PluginSha256SumsVerifier.SUMS_FILE), sb.toString(), StandardCharsets.UTF_8);
    }

    /**
     * 计算文件内容的 SHA-256，返回小写十六进制。
     *
     * @param file 待计算的文件
     * @return 64 位小写十六进制摘要
     */
    public static String sha256Hex(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                digest.update(buf, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
