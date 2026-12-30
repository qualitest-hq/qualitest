package com.qualitest.web.controller.openhttp;

import com.qualitest.flow.openhttp.OpenHttpRouteRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.handler.AbstractHandlerMapping;

/**
 * 无前缀入站映射。
 * 管理面 Controller 都未命中时，如果当前 method+path 已被开放入口占用，
 * 就把请求交给入站 Controller。
 * 不能给入站 Controller 挂通配路径，否则会抢走管理接口。
 */
@Component
public class OpenHttpHandlerMapping extends AbstractHandlerMapping {

    /** 用来判断当前请求的 method+path 是否已被开放入口占用 */
    private final OpenHttpRouteRegistry routeRegistry;
    /** 命中后固定转到入站处理方法 */
    private final HandlerMethod handlerMethod;

    public OpenHttpHandlerMapping(OpenHttpRouteRegistry routeRegistry, OpenHttpIngressController controller)
            throws NoSuchMethodException {
        this.routeRegistry = routeRegistry;
        this.handlerMethod = new HandlerMethod(
                controller,
                OpenHttpIngressController.class.getMethod(
                        "ingress", Object.class, HttpServletRequest.class));
        // 放在普通 Controller 映射之后，只有管理面未命中才轮到这里
        setOrder(1);
    }

    /**
     * 已占用则返回入站处理方法；未占用返回 null，让后续映射继续处理。
     */
    @Override
    protected Object getHandlerInternal(HttpServletRequest request) {
        if (!routeRegistry.occupied(request)) {
            return null;
        }
        return handlerMethod;
    }
}
