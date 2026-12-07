package com.qualitest.plugin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 平台插件宿主运行时配置，绑定配置前缀 qualitest.plugin。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "qualitest.plugin")
public class PluginProperties {

    /** 未配置时的默认插件目录（相对进程工作目录） */
    public static final String DEFAULT_PLUGIN_DIR = "plugins";

    /**
     * 插件目录（配置项 qualitest.plugin.discovery-dirs），只取第一项。
     * 上传 zip 解压到这里、启动只扫描这里、卸载删除这里的包文件夹；
     * 支持绝对路径或相对路径（相对进程工作目录），未配置时为 {@value #DEFAULT_PLUGIN_DIR}。
     */
    private List<String> discoveryDirs = new ArrayList<>();

    /**
     * 被测端业务 CLI 可执行文件所在目录（配置项 qualitest.plugin.cli-bin-dir）。
     * 本机调用时优先在此目录按文件名查找；推送制品时也优先在此目录取二进制。
     * 为空则本机调用回退操作系统 PATH，推送则改查插件目录下的制品路径。
     */
    private String cliBinDir = "";

    /**
     * 执行被测端 CLI 能力的超时时间，单位毫秒；本机与执行代理两种通道共用。
     */
    private long execTimeoutMs = 120_000L;

    /**
     * 探活超时，单位毫秒：CLI ping 与执行代理 /ping 共用。
     */
    private long pingTimeoutMs = 30_000L;

    /**
     * 执行代理推送安装（/install）超时，单位毫秒；含下载制品时间。
     */
    private long agentInstallTimeoutMs = 360_000L;

    /**
     * 执行代理其它管理调用（/bind-write、/uninstall）超时，单位毫秒。
     */
    private long agentAdminTimeoutMs = 60_000L;

    /**
     * 被测旁执行代理拉取制品时使用的质衡可达基址（无尾斜杠）。
     * 为空时，推送安装须由请求体提供 artifactPublicBaseUrl。
     */
    private String artifactPublicBaseUrl = "";

    /**
     * 制品短时下载 token 有效期，单位毫秒。
     */
    private long artifactTokenTtlMs = 300_000L;
}
