package com.qualitest.api.result;

import lombok.Data;

import java.util.Map;

/**
 * 调试台拼 URL 的结果。{{…}} 仍留在 URL 和头值里，由浏览器再替换。
 */
@Data
public class DebugHttpWirePackResult {

    /** 含 query 的完整 URL */
    private String fullUrl;

    /** 含 Cookie 头的请求头 */
    private Map<String, String> headers;
}
