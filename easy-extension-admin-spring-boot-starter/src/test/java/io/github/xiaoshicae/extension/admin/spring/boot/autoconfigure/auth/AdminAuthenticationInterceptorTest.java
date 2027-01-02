package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.EasyExtensionAdminAPI;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.EasyExtensionAdminAutoConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AdminAuthenticationInterceptorTest {
    private static final HandlerMethod API;

    static {
        try {
            API = new HandlerMethod(new EasyExtensionAdminAPI(null), "getConfigInfo");
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/easy-extension-admin/easy-extension-api/config-info");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private boolean passes(AdminAuthenticationProvider... providers) throws Exception {
        response.reset();
        return new AdminAuthenticationInterceptor(List.of(providers)).preHandle(request, response, API);
    }

    private void assertRefused(AdminAuthenticationProvider... providers) throws Exception {
        assertFalse(passes(providers));
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"msg\":\"Authentication required\""), response.getContentAsString());
    }

    private static AdminAuthenticationProvider asking(String challenge, boolean accepts) {
        return new AdminAuthenticationProvider() {
            @Override
            public boolean authenticate(HttpServletRequest request) {
                return accepts;
            }

            @Override
            public String getChallenge() {
                return challenge;
            }
        };
    }

    @Test
    public void testAllProvidersHaveToAccept() throws Exception {
        assertTrue(passes());
        assertTrue(passes(asking("Basic", true), asking(null, true)));
        assertRefused(asking("Basic", true), asking(null, false));
        assertRefused(asking("Basic", false), asking(null, true));
    }

    /** No bean method any more, but applications may still call it. */
    @Test
    @SuppressWarnings("removal")
    public void testTheDeprecatedFactoryMethodStillAsksTheProviders() throws Exception {
        EasyExtensionAdminAutoConfiguration configuration = new EasyExtensionAdminAutoConfiguration();
        assertTrue(configuration.easyExtensionAdminAuthenticationInterceptor(List.of(asking(null, true))).preHandle(request, response, API));
        assertFalse(configuration.easyExtensionAdminAuthenticationInterceptor(List.of(asking(null, false))).preHandle(request, response, API));
    }

    @Test
    public void testEveryChallengeIsSent() throws Exception {
        assertRefused(asking("Basic realm=\"a\"", false), asking(null, false), asking("", false), asking("Bearer", false));
        assertEquals(List.of("Basic realm=\"a\"", "Bearer"), response.getHeaders("WWW-Authenticate"));
    }

    /** Malformed credentials make many implementations throw: no reason for an error page, and never for an answer. */
    @Test
    public void testAProviderThatThrowsHasNotAccepted() throws Exception {
        AdminAuthenticationProvider decoding = new AdminAuthenticationProvider() {
            @Override
            public boolean authenticate(HttpServletRequest request) {
                return Base64.getDecoder().decode(request.getHeader("Authorization").substring("Basic ".length())).length > 0;
            }

            @Override
            public String getChallenge() {
                return "Basic";
            }
        };
        assertRefused(decoding);
        request.addHeader("Authorization", "Basic !!!");
        assertRefused(decoding);
        assertEquals("Basic", response.getHeader("WWW-Authenticate"));
    }

    @Test
    public void testOtherHandlersAreNotAsked() throws Exception {
        AdminAuthenticationInterceptor interceptor = new AdminAuthenticationInterceptor(List.of(asking("Basic", false)));
        assertTrue(interceptor.preHandle(request, response, new Object()));
        assertTrue(interceptor.preHandle(request, response, new HandlerMethod(this, "testOtherHandlersAreNotAsked")));
        assertEquals(200, response.getStatus());
    }
}
