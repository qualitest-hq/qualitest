package com.qualitest.api.result;

import lombok.Data;

import java.util.Map;

/**
 * 调试台装箱结果。{{…}} 仍留在 URL、头值和正文里，由浏览器再替换。
 * 无需正文时 bodyRaw / bodyKind 为 null。
 */
@Data
public class DebugHttpWirePackResult {

    /** 含 query 的完整 URL */
    private String fullUrl;

    /** 含 Cookie 头的请求头 */
    private Map<String, String> headers;

    /** 装箱后的正文；无需正文时为 null。{{…}} 仍保留 */
    private String bodyRaw;

    /** 正文 kind：json / urlencoded / raw；无正文时为 null */
    private String bodyKind;
}
