package com.qualitest.flow.context;

/**
 * 测试项目环境 URL 工具。
 * <p>
 * {@code envUrl} 只存一个前置 Base URL（纯字符串），不再接受多模块 JSON。
 */
public final class EnvUrlSupport {

    private EnvUrlSupport() {
    }

    /**
     * 无协议时补 {@code http://}，避免 URI 解析失败。
     */
    public static String ensureHttpSchemeForRequest(String baseUrl) {
        String u = baseUrl == null ? "" : baseUrl.trim();
        if (u.isEmpty()) {
            return "";
        }
        if (u.matches("(?i)^https?://.*")) {
            return u;
        }
        return "http://" + u;
    }
}
