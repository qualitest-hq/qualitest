package com.qualitest.web.controller.openhttp;

import com.qualitest.flow.openhttp.OpenHttpIngressService;
import com.qualitest.flow.openhttp.OpenHttpRouteCatalog;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 开放 HTTP 入站入口。
 * 只处理已被开放入口占用的 method+path。
 * 这里只拆请求：规范化 method / path，收集 query 与 headers，再交给入站服务。
 * 项目定位、未命中处理和跑图都不在本类完成。
 * 业务鉴权放在流图节点里，本入口不校验登录令牌。
 */
@RestController
public class OpenHttpIngressController {

    private final OpenHttpIngressService openHttpIngressService;

    public OpenHttpIngressController(OpenHttpIngressService openHttpIngressService) {
        this.openHttpIngressService = openHttpIngressService;
    }

    /**
     * 受理一次已登记的开放入站。
     * body 可选；没有请求体时 body 为 null。
     * 返回 DeferredResult，真正的 HTTP 响应在流图写出或失败收束时填入。
     */
    public DeferredResult<ResponseEntity<Object>> ingress(
            @RequestBody(required = false) Object body,
            HttpServletRequest request) {
        // 业务 path 就是请求 URI 本身，不再剥平台前缀
        String path = OpenHttpRouteCatalog.businessPath(request.getRequestURI(), request.getContextPath());
        String method = OpenHttpRouteCatalog.normalizeMethod(request.getMethod());
        Map<String, Object> query = new LinkedHashMap<>();
        request.getParameterMap().forEach((k, v) -> {
            // 单值参数直接放入；多值参数保留数组
            if (v != null && v.length == 1) {
                query.put(k, v[0]);
            } else if (v != null) {
                query.put(k, v);
            }
        });
        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        if (names != null) {
            while (names.hasMoreElements()) {
                String name = names.nextElement();
                headers.put(name, request.getHeader(name));
            }
        }
        return openHttpIngressService.handle(method, path, query, headers, body);
    }
}
