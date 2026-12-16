package com.qualitest.plugin.checksum;

import cn.hutool.crypto.digest.DigestUtil;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 按包根目录里的 SHA256SUMS 核对插件包文件是否完整。
 * <p>
 * 读取包内清单，对每个文件重算 SHA-256 并与清单中的摘要比较。
 * 哈希只根据包内文件当场计算，清单也只从该包根目录读取。
 * 缺少清单、清单格式不对、路径越出包根、清单中的文件缺失、
 * 包内多出未列入清单的文件、或摘要对不上时，抛出插件包校验失败。
 */
public final class PluginSha256SumsVerifier {

    /** 包根目录下的校验清单文件名 */
    public static final String SUMS_FILE = "SHA256SUMS";

    /**
     * 清单行格式：64 位十六进制摘要、空白、可选的星号、相对路径。
     * 星号表示按二进制读取，核对时仍按文件字节计算摘要。
     */
    private static final Pattern SUMS_LINE = Pattern.compile("^([0-9a-fA-F]{64})\\s+\\*?(.+)$");

    private PluginSha256SumsVerifier() {
    }

    /**
     * 校验包目录中的文件是否都能在 SHA256SUMS 中找到，且重算摘要与清单记录相同。
     * 清单文件自身不列入摘要；其余常规文件都必须出现在清单中。
     *
     * @param packageRoot 含说明书的包根目录
     */
    public static void verify(Path packageRoot) {
        if (packageRoot == null || !Files.isDirectory(packageRoot)) {
            throw checksumInvalid("插件目录无效");
        }
        Path sumsPath = packageRoot.resolve(SUMS_FILE);
        if (!Files.isRegularFile(sumsPath)) {
            throw checksumInvalid("缺少 " + SUMS_FILE);
        }
        // 先读清单，再列出包内实际文件
        Map<String, String> expected = parseSums(packageRoot, sumsPath);
        Set<String> actualFiles = listPackageFiles(packageRoot);
        // 清单写了但磁盘上没有的文件
        for (String listed : expected.keySet()) {
            if (!actualFiles.contains(listed)) {
                throw checksumInvalid("清单中的文件不存在: " + listed);
            }
        }
        // 磁盘上有的文件必须在清单中，并核对摘要
        for (String actual : actualFiles) {
            String expectedHash = expected.get(actual);
            if (expectedHash == null) {
                throw checksumInvalid("包内文件未列入 " + SUMS_FILE + ": " + actual);
            }
            String actualHash = DigestUtil.sha256Hex(packageRoot.resolve(actual).toFile());
            if (!expectedHash.equals(actualHash)) {
                throw checksumInvalid("文件摘要不匹配: " + actual);
            }
        }
    }

    /**
     * 解析包内校验清单，得到「相对路径 → 小写摘要」。
     * 空行跳过；重复路径、绝对路径、跳出包根的路径、把清单自身写入清单，均拒绝。
     *
     * @param packageRoot 包根目录，用于判断清单路径是否仍在包内
     * @param sumsPath    清单文件路径
     * @return 清单中的路径与摘要；至少包含一条有效记录
     */
    private static Map<String, String> parseSums(Path packageRoot, Path sumsPath) {
        String text;
        try {
            text = Files.readString(sumsPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw checksumInvalid("无法读取 " + SUMS_FILE, e);
        }
        Map<String, String> expected = new LinkedHashMap<>();
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = SUMS_LINE.matcher(line);
            if (!matcher.matches()) {
                throw checksumInvalid(SUMS_FILE + " 第 " + (i + 1) + " 行格式无效");
            }
            String hash = matcher.group(1).toLowerCase(Locale.ROOT);
            String relative = normalizeListedPath(packageRoot, matcher.group(2), i + 1);
            if (SUMS_FILE.equals(relative)) {
                throw checksumInvalid(SUMS_FILE + " 不应列入自身");
            }
            if (expected.containsKey(relative)) {
                throw checksumInvalid(SUMS_FILE + " 重复路径: " + relative);
            }
            expected.put(relative, hash);
        }
        if (expected.isEmpty()) {
            throw checksumInvalid(SUMS_FILE + " 为空");
        }
        return expected;
    }

    /**
     * 把清单中的路径收成包内相对路径，分隔符统一为 /，并确认解析后仍落在包根之内。
     *
     * @param packageRoot 包根目录
     * @param raw         清单行里的原始路径
     * @param lineNo      清单行号，用于错误提示
     * @return 规范化后的包内相对路径
     */
    private static String normalizeListedPath(Path packageRoot, String raw, int lineNo) {
        String relative = raw.replace('\\', '/').trim();
        while (relative.startsWith("./")) {
            relative = relative.substring(2);
        }
        // 空路径、绝对路径、带盘符的路径都不允许
        if (relative.isEmpty() || relative.startsWith("/") || relative.contains(":")) {
            throw checksumInvalid(SUMS_FILE + " 第 " + lineNo + " 行路径非法");
        }
        Path root = packageRoot.toAbsolutePath().normalize();
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root)) {
            throw checksumInvalid(SUMS_FILE + " 第 " + lineNo + " 行路径越界");
        }
        String normalized = root.relativize(resolved).toString().replace('\\', '/');
        if (normalized.isEmpty() || normalized.startsWith("..")) {
            throw checksumInvalid(SUMS_FILE + " 第 " + lineNo + " 行路径越界");
        }
        return normalized;
    }

    /**
     * 列出包内除校验清单自身以外的全部常规文件相对路径。
     *
     * @param packageRoot 包根目录
     * @return 相对路径集合，分隔符为 /
     */
    private static Set<String> listPackageFiles(Path packageRoot) {
        Set<String> files = new LinkedHashSet<>();
        Path root = packageRoot.toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(packageRoot)) {
            walk.filter(Files::isRegularFile).forEach(p -> {
                String relative = root.relativize(p.toAbsolutePath().normalize())
                        .toString()
                        .replace('\\', '/');
                if (!SUMS_FILE.equals(relative)) {
                    files.add(relative);
                }
            });
        } catch (IOException e) {
            throw checksumInvalid("无法列举插件包文件", e);
        }
        return files;
    }

    /**
     * 构造插件包校验失败异常。
     *
     * @param message 失败原因
     * @return 带校验失败原因码的异常
     */
    private static PluginException checksumInvalid(String message) {
        return new PluginException(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, message);
    }

    /**
     * 构造带底层原因的插件包校验失败异常。
     *
     * @param message 失败原因
     * @param cause   读文件等底层异常
     * @return 带校验失败原因码的异常
     */
    private static PluginException checksumInvalid(String message, Throwable cause) {
        return new PluginException(PluginErrorCode.PACKAGE_CHECKSUM_INVALID, message, cause);
    }
}
