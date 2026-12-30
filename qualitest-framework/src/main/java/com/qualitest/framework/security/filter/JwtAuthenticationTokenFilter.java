package com.qualitest.framework.security.filter;

import com.qualitest.common.core.domain.model.LoginUser;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.common.utils.StringUtils;
import com.qualitest.framework.web.service.TokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Web 登录令牌过滤器。
 * 请求带有效登录令牌时，把登录用户写入安全上下文。
 * 没有令牌、令牌无效，或上下文里已经有认证信息时，本过滤器不拒绝请求，继续交给后续过滤和访问控制。
 * 路径是否必须登录，由后续的匿名放行和登录校验规则决定。
 *
 * @author qualitest
 */
@Component
public class JwtAuthenticationTokenFilter extends OncePerRequestFilter {
    /** 登录令牌解析与缓存读取 */
    @Autowired
    private TokenService tokenService;

    /**
     * 有登录用户且当前上下文尚未认证时写入认证信息，然后放行。
     * 取不到登录用户时不拦截，匿名请求继续往后走。
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LoginUser loginUser = tokenService.getLoginUser(request);
        if (StringUtils.isNotNull(loginUser) && StringUtils.isNull(SecurityUtils.getAuthentication())) {
            // 剩余有效期不足时刷新缓存中的登录用户
            tokenService.verifyToken(loginUser);
            UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
            authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authenticationToken);
        }
        chain.doFilter(request, response);
    }
}
