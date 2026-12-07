package com.qualitest.plugin.config;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;

/**
 * 解析平台插件在质衡本机上的唯一插件目录。
 * <p>
 * 上传落盘、启动发现、卸载删除、制品定位与 UI 资源读取都走同一目录，
 * 避免装到 A 目录、发现扫 B 目录。
 */
@Component
@RequiredArgsConstructor
public class PluginPaths {

    private final PluginProperties pluginProperties;

    /**
     * 解析插件目录（规范化后的绝对路径）。
     * 取 qualitest.plugin.discovery-dirs 的第一项非空值；相对路径相对进程工作目录；
     * 未配置时为 {@link PluginProperties#DEFAULT_PLUGIN_DIR}。
     * 每个插件包落在本目录下以插件 id 命名的子目录中。
     */
    public Path resolvePluginRoot() {
        List<String> dirs = pluginProperties.getDiscoveryDirs();
        String raw = PluginProperties.DEFAULT_PLUGIN_DIR;
        if (dirs != null) {
            for (String dir : dirs) {
                if (dir != null && !dir.isBlank()) {
                    raw = dir.trim();
                    break;
                }
            }
        }
        return Path.of(raw).toAbsolutePath().normalize();
    }

    /**
     * 解析某插件包在插件目录下的文件夹；插件 id 含 .. 等跳出插件目录时拒绝。
     */
    public Path resolvePackageDir(String pluginId) {
        Path root = resolvePluginRoot();
        Path target = root.resolve(pluginId == null ? "" : pluginId.trim()).normalize();
        if (target.equals(root) || !target.startsWith(root)) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "非法插件 id 路径");
        }
        return target;
    }

    /**
     * 解析插件包内的相对文件；跳出包文件夹时拒绝。
     */
    public Path resolvePackageFile(String pluginId, String relative) {
        Path pkgDir = resolvePackageDir(pluginId);
        Path file = pkgDir.resolve(relative == null ? "" : relative).normalize();
        if (file.equals(pkgDir) || !file.startsWith(pkgDir)) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "非法插件资源路径");
        }
        return file;
    }
}
