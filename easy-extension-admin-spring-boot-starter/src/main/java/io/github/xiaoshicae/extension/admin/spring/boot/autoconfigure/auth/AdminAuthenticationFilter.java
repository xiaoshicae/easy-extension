package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.io.IOException;
import java.util.List;

/**
 * Path-based variant of {@link AdminAuthenticationInterceptor}, for applications that registered it by hand.
 *
 * @deprecated the admin module registers {@link AdminAuthenticationInterceptor}, which does not depend on the path.
 */
@Deprecated(since = "5.1.0", forRemoval = true)
public class AdminAuthenticationFilter extends OncePerRequestFilter {
    private final AdminAuthenticationInterceptor delegate;
    private final PathPattern adminApi;

    public AdminAuthenticationFilter(List<AdminAuthenticationProvider> providers, String adminPath) {
        this.delegate = new AdminAuthenticationInterceptor(providers);
        this.adminApi = PathPatternParser.defaultInstance.parse(
                (adminPath != null ? adminPath : "/easy-extension-admin") + "/easy-extension-api/**");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // parsed the way Spring MVC does: without context and servlet path, decoded, path parameters ignored
        boolean isAdminApi = adminApi.matches(ServletRequestPathUtils.parse(request).pathWithinApplication());
        if (!isAdminApi || delegate.authenticate(request, response)) {
            filterChain.doFilter(request, response);
        }
    }
}
