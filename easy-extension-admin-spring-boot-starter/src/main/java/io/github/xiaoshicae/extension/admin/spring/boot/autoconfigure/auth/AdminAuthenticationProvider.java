package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import jakarta.servlet.http.HttpServletRequest;

/**
 * SPI (Service Provider Interface) for custom authentication in the admin module.
 * <p>
 * Implement this interface to provide custom authentication logic for the admin API.
 * Register your implementation as a Spring bean and it will be automatically picked up.
 * </p>
 *
 * <p>Example: everyone in a role of the application, which Spring Security also answers through the request</p>
 * <pre>{@code
 * @Bean
 * AdminAuthenticationProvider adminAuthentication() {
 *     return request -> request.isUserInRole("OPS");
 * }
 * }</pre>
 * <p>For HTTP Basic with one username and password, {@code easy-extension.admin.auth.basic} is enough.</p>
 */
public interface AdminAuthenticationProvider {

    /**
     * Check if the incoming request is authenticated.
     *
     * @param request the current HTTP request
     * @return true if authenticated, false otherwise (will result in 401 response, like an exception)
     */
    boolean authenticate(HttpServletRequest request);

    /**
     * Return the WWW-Authenticate challenge header value.
     * <p>
     * This is sent back to the client when authentication fails.
     * Common values: "Basic realm=\"Easy Extension Admin\"" for Basic Auth,
     * "Bearer realm=\"Easy Extension Admin\"" for Bearer tokens.
     * Returns null if no challenge header is needed.
     * </p>
     *
     * @return the challenge header value, or null
     */
    default String getChallenge() {
        return null;
    }
}
