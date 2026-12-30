package com.qualitest.web.controller.test;

import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.api.params.DebugHttpWirePackParams;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.result.DebugHttpWirePackResult;
import com.qualitest.api.service.IDebugHttpForwardService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API 调试 HTTP 转发与调试台装箱。
 * 路径仍与 /api/project 的 Project Token 分离；调用方须登录，并具备当前项目的接口查看权限。
 * 装箱拼 URL、请求头和可序列化正文；真正发出请求走转发接口。
 */
@Slf4j
@RestController
@RequestMapping("/test")
@AllArgsConstructor
public class TestHttpForwardController {

    private final IDebugHttpForwardService debugHttpForwardService;

    /**
     * 按转发参数发出 HTTP 请求。
     * 须登录，并具备请求体 testProjectId 对应项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#params.testProjectId, 'api:view')")
    @PostMapping("/http-forward")
    public DebugHttpForwardResult httpForward(@RequestBody DebugHttpForwardParams params) {
        log.debug("test http-forward correlationId={} url={}",
                params != null ? params.getCorrelationId() : null,
                params != null ? params.getUrl() : null);
        return debugHttpForwardService.forward(params);
    }

    /**
     * 调试台拼 URL、请求头和可序列化正文。不替换 {{…}}，花括号原样返回。
     * 调试台拿到结果后再按宽松规则替换：未定义当成空串。
     * form-data 文件与 binary 仍由浏览器组。
     * 须登录，并具备请求体 testProjectId 对应项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#params.testProjectId, 'api:view')")
    @PostMapping("/http-wire")
    public DebugHttpWirePackResult httpWire(@RequestBody DebugHttpWirePackParams params) {
        return debugHttpForwardService.packWire(params);
    }
}
