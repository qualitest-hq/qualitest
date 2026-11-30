package com.qualitest.project.support;

/**
 * 环境变量保留键。
 * <p>
 * {@code baseUrl} 只由环境表 {@code env_url} 列提供，跑流时注入只读 {@code {{env.baseUrl}}}。
 * 禁止写入环境变量 JSON，也禁止经 extract 写入 {@code env.baseUrl} 及其子路径。
 */
public final class EnvVariableKeys {

    /** 保留键名：Base URL，权威字段为环境表 env_url。 */
    public static final String BASE_URL = "baseUrl";

    private EnvVariableKeys() {
    }

    /**
     * 点分相对路径（可无点）的首段是否为保留键。
     * {@code baseUrl}、{@code baseUrl.x} 均视为保留。
     */
    public static boolean isReservedRelativePath(String relativeDotPath) {
        if (relativeDotPath == null || relativeDotPath.isBlank()) {
            return false;
        }
        String trimmed = relativeDotPath.trim();
        int dot = trimmed.indexOf('.');
        String head = (dot < 0 ? trimmed : trimmed.substring(0, dot)).trim();
        return !head.isEmpty() && BASE_URL.equalsIgnoreCase(head);
    }
}
