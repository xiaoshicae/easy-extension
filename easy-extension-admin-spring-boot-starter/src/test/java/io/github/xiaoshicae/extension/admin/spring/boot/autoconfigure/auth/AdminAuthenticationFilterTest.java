package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.EasyExtensionAdminAutoConfiguration;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("removal")
public class AdminAuthenticationFilterTest {

    private static int status(String contextPath, String uri) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setContextPath(contextPath);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new AdminAuthenticationFilter(List.of(r -> false), "/admin").doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    public void testThePathIsReadTheWaySpringMvcDoes() throws Exception {
        assertEquals(401, status("", "/admin/easy-extension-api/businesses"));
        assertEquals(401, status("/app", "/app/admin/easy-extension-api/businesses"));
        assertEquals(401, status("", "/admin;x=1/easy-extension-api/businesses"));
        assertEquals(401, status("", "/%61dmin/easy-extension-api/businesses"));
        assertEquals(200, status("", "/orders"));
    }

    private static boolean passes(String uri, AdminAuthenticationProvider... providers) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        new AdminAuthenticationFilter(List.of(providers), "/admin").doFilter(new MockHttpServletRequest("GET", uri), new MockHttpServletResponse(), chain);
        return chain.getRequest() != null;
    }

    @Test
    public void testEveryProviderMustAcceptTheRequest() throws Exception {
        String api = "/admin/easy-extension-api/businesses";
        assertTrue(passes(api));
        assertTrue(passes(api, request -> true, request -> true));
        assertFalse(passes(api, request -> true, request -> false));
        assertFalse(passes(api, request -> false, request -> true));
        assertTrue(passes("/orders", request -> false));
    }

    /** Applications may still register the filter themselves. */
    @Test
    public void testTheRegistrationPutsTheFilterFirst() throws Exception {
        EasyExtensionAdminConfigurationProperties properties = new EasyExtensionAdminConfigurationProperties();
        properties.setPath("/ops");
        var registration = new EasyExtensionAdminAutoConfiguration().adminAuthenticationFilterRegistration(List.of(request -> false), properties);

        assertEquals(Set.of("/*"), Set.copyOf(registration.getUrlPatterns()));
        assertEquals("easyExtensionAdminAuthenticationFilter", registration.getFilterName());
        assertEquals(Ordered.HIGHEST_PRECEDENCE + 10, registration.getOrder());
        MockHttpServletResponse response = new MockHttpServletResponse();
        registration.getFilter().doFilter(new MockHttpServletRequest("GET", "/ops/easy-extension-api/businesses"), response, new MockFilterChain());
        assertEquals(401, response.getStatus());
    }

    @Test
    public void testARejectedRequestIsToldHowToAuthenticate() throws Exception {
        AdminAuthenticationProvider silent = request -> false;
        AdminAuthenticationProvider basic = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Ops");
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(new AdminAuthenticationInterceptor(List.of(silent, basic)).authenticate(new MockHttpServletRequest(), response));

        assertEquals(401, response.getStatus());
        assertEquals(List.of("Basic realm=\"Ops\""), response.getHeaders("WWW-Authenticate"));
        assertEquals("application/json;charset=UTF-8", response.getContentType());
        assertTrue(response.getContentAsString().startsWith("{\"code\":\"B00000\",\"msg\":\"Authentication required\",\"data\":null,"),
                response.getContentAsString());
    }
}
