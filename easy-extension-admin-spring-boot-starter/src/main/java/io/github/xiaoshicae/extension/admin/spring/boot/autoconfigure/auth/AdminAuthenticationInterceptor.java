package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.EasyExtensionAdminAPI;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Enforces the configured {@link AdminAuthenticationProvider}s on the admin API.
 * <p>
 * It decides by the controller Spring MVC selected, not by the request path: a context path, a servlet path, path
 * parameters or percent-encoding change how the path is written, but never which controller answers.
 * </p>
 * <p>
 * Without providers every request passes; with several, all of them must accept the request.
 * </p>
 */
public class AdminAuthenticationInterceptor implements HandlerInterceptor {
    private static final Logger logger = LoggerFactory.getLogger(AdminAuthenticationInterceptor.class);

    private final List<AdminAuthenticationProvider> providers;

    public AdminAuthenticationInterceptor(List<AdminAuthenticationProvider> providers) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        return !isAdminApi(handler) || authenticate(request, response);
    }

    private static boolean isAdminApi(Object handler) {
        return handler instanceof HandlerMethod method && EasyExtensionAdminAPI.class.isAssignableFrom(method.getBeanType());
    }

    private static boolean accepts(AdminAuthenticationProvider provider, HttpServletRequest request) {
        try {
            return provider.authenticate(request);
        } catch (RuntimeException e) {
            logger.warn("[Easy Extension] {} failed to authenticate a request to the admin API", provider.getClass().getName(), e);
            return false;
        }
    }

    /** Whether the request may proceed; otherwise the 401 response has been written. */
    boolean authenticate(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (providers.stream().allMatch(provider -> accepts(provider, request))) {
            return true;
        }
        logger.warn("[Easy Extension] admin API authentication failed: {} {}", request.getMethod(), request.getRequestURI());
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        for (AdminAuthenticationProvider provider : providers) {
            String challenge = provider.getChallenge();
            if (challenge != null && !challenge.isEmpty()) {
                response.addHeader("WWW-Authenticate", challenge);
            }
        }
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"B00000\",\"msg\":\"Authentication required\",\"data\":null,\"total\":null,"
                + "\"timestamp\":\"" + Instant.now() + "\"}");
        return false;
    }
}
