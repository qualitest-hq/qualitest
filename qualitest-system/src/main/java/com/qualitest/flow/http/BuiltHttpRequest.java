package com.qualitest.flow.http;

import com.qualitest.api.params.DebugHttpForwardParams;
import lombok.Getter;

import java.util.Map;

/**
 * HTTP 节点组包结果：转发参数与步骤报告请求快照。
 */
@Getter
public class BuiltHttpRequest {

    private final DebugHttpForwardParams forwardParams;
    private final String method;
    private final String url;
    private final Map<String, Object> requestSnapshot;

    public BuiltHttpRequest(DebugHttpForwardParams forwardParams,
                            String method,
                            String url,
                            Map<String, Object> requestSnapshot) {
        this.forwardParams = forwardParams;
        this.method = method;
        this.url = url;
        this.requestSnapshot = requestSnapshot;
    }
}
