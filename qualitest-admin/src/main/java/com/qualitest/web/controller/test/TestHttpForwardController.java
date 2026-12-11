package com.qualitest.web.controller.test;

import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.api.params.DebugHttpWirePackParams;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.result.DebugHttpWirePackResult;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.flow.http.HttpWirePacker;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * API 调试 HTTP 转发（需登录 JWT；路径与 /api/project 的 Project Token 分离）
 */
@Slf4j
@RestController
@RequestMapping("/test")
@AllArgsConstructor
public class TestHttpForwardController {

    private final IDebugHttpForwardService debugHttpForwardService;

    @PostMapping("/http-forward")
    public DebugHttpForwardResult httpForward(@RequestBody DebugHttpForwardParams params) {
        log.debug("test http-forward correlationId={} url={}",
                params != null ? params.getCorrelationId() : null,
                params != null ? params.getUrl() : null);
        return debugHttpForwardService.forward(params);
    }

    /**
     * 调试台拼 URL 和请求头。不替换 {{…}}，花括号原样返回。
     * 调试台拿到结果后再按宽松规则替换：未定义当成空串。
     * 请求体仍由浏览器组装，不进这个接口。
     */
    @PostMapping("/http-wire")
    public DebugHttpWirePackResult httpWire(@RequestBody DebugHttpWirePackParams params) {
        DebugHttpWirePackParams body = params == null ? new DebugHttpWirePackParams() : params;
        HttpWirePacker.PackedHttpWire packed = HttpWirePacker.pack(
                body.getBaseUrl(),
                body.getApiPath(),
                toRows(body.getPathParams()),
                toRows(body.getQueryParams()),
                body.getHeaders(),
                toRows(body.getCookieRows()),
                true);
        DebugHttpWirePackResult result = new DebugHttpWirePackResult();
        result.setFullUrl(packed.fullUrl());
        result.setHeaders(packed.headers());
        return result;
    }

    private static List<Map<String, Object>> toRows(List<DebugHttpWirePackParams.Row> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (DebugHttpWirePackParams.Row row : rows) {
            if (row == null) {
                continue;
            }
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", row.getName());
            map.put("value", row.getValue());
            if (row.getEnabled() != null) {
                map.put("_enabled", row.getEnabled());
            }
            out.add(map);
        }
        return out;
    }
}
