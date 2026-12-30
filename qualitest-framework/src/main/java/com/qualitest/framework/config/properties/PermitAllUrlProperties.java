package com.qualitest.framework.config.properties;

import com.qualitest.common.annotation.Anonymous;
import org.apache.commons.lang3.RegExUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.*;
import java.util.regex.Pattern;

/**
 * 收集允许匿名访问的地址。
 * 启动时扫描控制器和方法上的匿名访问注解，把对应路径放进列表。
 * 路径变量会替换成通配符，供安全过滤链按匿名放行。
 * 项目开放导入和 MCP 入口靠类上的匿名注解进入本列表，因此不要求管理端登录令牌。
 *
 * @author qualitest
 */
@Configuration
public class PermitAllUrlProperties implements InitializingBean, ApplicationContextAware {
    /** 匹配路径中的 {变量} */
    private static final Pattern PATTERN = Pattern.compile("\\{(.*?)\\}");
    /** 路径变量替换成的通配符 */
    public String ASTERISK = "*";
    /** 用于取出全部请求映射 */
    private ApplicationContext applicationContext;
    /** 允许匿名访问的路径 */
    private List<String> urls = new ArrayList<>();

    /**
     * 扫描全部请求映射，收集带匿名访问注解的路径。
     */
    @Override
    public void afterPropertiesSet() {
        RequestMappingHandlerMapping mapping = applicationContext.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> map = mapping.getHandlerMethods();

        map.keySet().forEach(info -> {
            HandlerMethod handlerMethod = map.get(info);

            // 方法上标了匿名访问时，把路径变量换成通配符后加入白名单
            Anonymous method = AnnotationUtils.findAnnotation(handlerMethod.getMethod(), Anonymous.class);
            Optional.ofNullable(method).ifPresent(anonymous -> Objects.requireNonNull(info.getPathPatternsCondition().getPatternValues()) //
                    .forEach(url -> urls.add(RegExUtils.replaceAll(url, PATTERN, ASTERISK))));

            // 类上标了匿名访问时，该类全部映射同样加入白名单
            Anonymous controller = AnnotationUtils.findAnnotation(handlerMethod.getBeanType(), Anonymous.class);
            Optional.ofNullable(controller).ifPresent(anonymous -> Objects.requireNonNull(info.getPathPatternsCondition().getPatternValues())
                    .forEach(url -> urls.add(RegExUtils.replaceAll(url, PATTERN, ASTERISK))));
        });
    }

    @Override
    public void setApplicationContext(ApplicationContext context) throws BeansException {
        this.applicationContext = context;
    }

    /**
     * 返回已收集的匿名访问路径。
     *
     * @return 匿名访问路径列表
     */
    public List<String> getUrls() {
        return urls;
    }

    /**
     * 覆盖匿名访问路径列表。
     *
     * @param urls 匿名访问路径列表
     */
    public void setUrls(List<String> urls) {
        this.urls = urls;
    }
}
