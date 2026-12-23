package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
