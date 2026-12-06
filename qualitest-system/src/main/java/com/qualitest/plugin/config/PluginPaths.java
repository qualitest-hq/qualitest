package com.qualitest.plugin.config;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * 解析平台插件在质衡本机上的目录路径。
 * <p>
 * 上传 zip 安装时的落盘根目录、启动后扫描已安装包时的根目录，都走这里的同一套规则，
 * 避免两处各自计算导致装到 A 目录、发现扫 B 目录。
 */
@Component
@RequiredArgsConstructor
public class PluginPaths {

    private final PluginProperties pluginProperties;

    /**
     * 解析插件 zip 安装根目录（规范化后的绝对路径）。
     * 读取 qualitest.plugin.install-dir：支持绝对路径与相对路径；
     * 相对路径相对进程工作目录（user.dir，本地启动通常即仓库/模块目录）；
     * 未配置或空白时默认 {@link PluginProperties#DEFAULT_INSTALL_DIR}。
     * 每个插件包最终落在本根目录下以插件 id 命名的子目录中。
     */
    public Path resolveInstallRoot() {
        String configured = pluginProperties.getInstallDir();
        String raw = (configured == null || configured.isBlank())
                ? PluginProperties.DEFAULT_INSTALL_DIR
                : configured.trim();
        return Path.of(raw).toAbsolutePath().normalize();
    }
}
