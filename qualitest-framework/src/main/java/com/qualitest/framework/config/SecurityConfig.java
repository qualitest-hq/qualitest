package com.qualitest.framework.config;

import com.qualitest.flow.openhttp.OpenHttpRouteRegistry;
import com.qualitest.framework.config.properties.PermitAllUrlProperties;
import com.qualitest.framework.security.filter.JwtAuthenticationTokenFilter;
import com.qualitest.framework.security.filter.ProjectTokenFilter;
import com.qualitest.framework.security.handle.AuthenticationEntryPointImpl;
import com.qualitest.framework.security.handle.LogoutSuccessHandlerImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.web.filter.CorsFilter;
import jakarta.servlet.DispatcherType;

/**
 * Web 安全过滤链。
 * 登录令牌过滤器只负责识别已登录用户，路径是否匿名由本过滤链的放行规则决定。
 * 标了匿名访问注解的路径、登录注册验证码、静态资源、已登记的开放入口 method+path 可以不登录。
 * 项目开放导入和 MCP 入口靠匿名访问注解进入白名单，随后再校验请求头里的项目令牌。
 * 其余请求必须已登录。
 * 未登录访问受保护路径时，由认证失败处理返回未授权。
 *
 * @author qualitest
 */
@EnableMethodSecurity(securedEnabled = true)
@Configuration
public class SecurityConfig {
    /**
     * 未登录访问受保护路径时的处理
     */
    @Autowired
    private AuthenticationEntryPointImpl unauthorizedHandler;

    /**
     * 退出成功处理
     */
    @Autowired
    private LogoutSuccessHandlerImpl logoutSuccessHandler;

    /**
     * Web 登录令牌过滤器，有令牌才写入登录用户
     */
    @Autowired
    private JwtAuthenticationTokenFilter authenticationTokenFilter;

    /**
     * 项目开放接口的项目令牌过滤器
     */
    @Autowired
    private ProjectTokenFilter projectTokenFilter;

    /**
     * 跨域过滤器
     */
    @Autowired
    private CorsFilter corsFilter;

    /**
     * 匿名访问地址列表，来自控制器或方法上的匿名访问注解。
     * 含项目开放导入和 MCP 入口，这些路径不要求管理端登录令牌。
     */
    @Autowired
    private PermitAllUrlProperties permitAllUrl;

    /** 判断当前请求的 method+path 是否已被开放入口占用，占用后才允许匿名访问 */
    @Autowired
    private OpenHttpRouteRegistry openHttpRouteRegistry;

    /**
     * 身份验证实现
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    /**
     * anyRequest          |   匹配所有请求路径
     * access              |   SpringEl表达式结果为true时可以访问
     * anonymous           |   匿名可以访问
     * denyAll             |   用户不能访问
     * fullyAuthenticated  |   用户完全认证可以访问（非remember-me下自动登录）
     * hasAnyAuthority     |   如果有参数，参数表示权限，则其中任何一个权限可以访问
     * hasAnyRole          |   如果有参数，参数表示角色，则其中任何一个角色可以访问
     * hasAuthority        |   如果有参数，参数表示权限，则其权限可以访问
     * hasIpAddress        |   如果有参数，参数表示IP地址，如果用户IP和参数匹配，则可以访问
     * hasRole             |   如果有参数，参数表示角色，则其角色可以访问
     * permitAll           |   用户可以任意访问
     * rememberMe          |   允许通过remember-me登录的用户访问
     * authenticated       |   用户登录后可访问
     */
    @Bean
    protected SecurityFilterChain filterChain(HttpSecurity httpSecurity) throws Exception {
        return httpSecurity
                // CSRF禁用，因为不使用session
                .csrf(AbstractHttpConfigurer::disable)
                // 禁用HTTP响应标头
                .headers((headersCustomizer) -> headersCustomizer
                        .cacheControl(HeadersConfigurer.CacheControlConfig::disable)
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin))
                // 未登录访问受保护路径时返回未授权
                .exceptionHandling(exception -> exception.authenticationEntryPoint(unauthorizedHandler))
                // 基于token，所以不需要session
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests((requests) -> {
                    // SSE / 异步响应在 worker 线程 send 时会触发 ASYNC 二次分发；
                    // 初始 REQUEST 已完成鉴权，此处放行 ASYNC 避免 AuthorizationDeniedException。
                    requests.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll();
                    // 控制器或方法标了匿名访问注解的路径，不要求管理端登录；含 /api/project 开放导入和 MCP
                    permitAllUrl.getUrls().forEach(url -> requests.requestMatchers(url).permitAll());
                    // 对于登录login 注册register 验证码captchaImage 允许匿名访问
                    requests.requestMatchers("/login", "/register", "/captchaImage").permitAll()
                            // 静态资源，可匿名访问
                            .requestMatchers(HttpMethod.GET, "/", "/*.html", "/**.html", "/**.css", "/**.js", "/profile/**").permitAll()
                            .requestMatchers("/swagger-ui.html", "/v3/api-docs/**", "/swagger-ui/**", "/druid/**").permitAll()
                            // 被测旁执行代理凭短时 token 拉取制品（无用户 JWT）
                            .requestMatchers(HttpMethod.GET, "/project/pluginHost/artifact/**").permitAll()
                            // 只有已被开放入口占用的 method+path 才匿名放行；未占用的请求仍要登录
                            .requestMatchers(request -> openHttpRouteRegistry.occupied(request))
                            .permitAll()
                            // 除上面外的所有请求全部需要鉴权认证
                            .anyRequest().authenticated();
                })
                // 添加Logout filter
                .logout(logout -> logout.logoutUrl("/logout").logoutSuccessHandler(logoutSuccessHandler))
                // 有登录令牌时写入登录用户，没有令牌不在此拒绝
                .addFilterBefore(authenticationTokenFilter, UsernamePasswordAuthenticationFilter.class)
                // 登录令牌过滤器之后执行；仅 /api/project/ 路径校验项目令牌
                .addFilterAfter(projectTokenFilter, JwtAuthenticationTokenFilter.class)
                // 添加CORS filter
                .addFilterBefore(corsFilter, JwtAuthenticationTokenFilter.class)
                .addFilterBefore(corsFilter, LogoutFilter.class)
                .build();
    }

    /**
     * 强散列哈希加密实现
     */
    @Bean
    public BCryptPasswordEncoder bCryptPasswordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
