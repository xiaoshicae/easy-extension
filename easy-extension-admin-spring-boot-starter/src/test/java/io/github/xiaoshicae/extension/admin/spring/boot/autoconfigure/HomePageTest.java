package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import io.github.xiaoshicae.extension.admin.webfixture.OwnMvcConfiguration;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurationSupport;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.List;

import static io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.RunningHost.*;
import static org.junit.jupiter.api.Assertions.*;

/** The address of the admin leads to its page, whatever is in front of the application and whoever forwards to it. */
public class HomePageTest {
    private static final String LENIENT = "--easy-extension.allow-unknown-business=true";

    private static void assertPageOpens(RunningHost app, String home) throws Exception {
        assertPageOpens(app, "", "", home);
    }

    /**
     * Opens an address the way a browser does, through a proxy that replaces the first part of the path before it asks the
     * application.
     */
    private static void assertPageOpens(RunningHost app, String publicPart, String part, String rest) throws Exception {
        HttpResponse<String> redirect = app.get(part + rest);
        assertEquals(302, redirect.statusCode(), part + rest);
        URI page = URI.create("https://public.example" + publicPart + rest).resolve(redirect.headers().firstValue("Location").orElseThrow());
        assertEquals("public.example", page.getHost(), page.toString());
        assertTrue(page.getRawPath().startsWith(publicPart + "/"), page.toString());
        HttpResponse<String> response = app.get(part + page.getRawPath().substring(publicPart.length()));
        assertEquals(200, response.statusCode(), page.toString());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"), page.toString());
        assertEquals("no-cache", response.headers().firstValue("Cache-Control").orElse(null), page.toString());
    }

    @Test
    public void testThePageOpensWhereverItIs() throws Exception {
        try (RunningHost app = start()) {
            assertPageOpens(app, ADMIN);
            assertPageOpens(app, ADMIN + "/");
        }
        try (RunningHost app = start("--server.servlet.context-path=/app", "--spring.mvc.servlet.path=/mvc")) {
            assertPageOpens(app, "/app/mvc" + ADMIN);
            assertPageOpens(app, "/app/mvc" + ADMIN + "/");
        }
        // the last one looks like the scheme of an address
        for (String path : List.of("/扩展", "/ops/扩展 点", "/ops:admin")) {
            try (RunningHost app = start("--easy-extension.admin.path=" + path)) {
                String encoded = URI.create("").resolve(path.replace(" ", "%20")).toASCIIString();
                assertPageOpens(app, encoded);
                assertPageOpens(app, encoded + "/");
            }
        }
    }

    @Test
    public void testThePageOpensBehindAProxyThatChangesThePath() throws Exception {
        for (String context : List.of("", "/app")) {
            try (RunningHost app = start("--server.servlet.context-path=" + context)) {
                // without the prefix
                assertPageOpens(app, "/shop", context, ADMIN);
                assertPageOpens(app, "/shop", context, ADMIN + "/");
                // under another name, e.g. location /shop-admin/ { proxy_pass http://app/easy-extension-admin/; }
                assertPageOpens(app, "/shop-admin", context + ADMIN, "/");
                assertPageOpens(app, "/tools/shop-admin", context + ADMIN, "/");
            }
        }
    }

    @Configuration
    @EnableWebMvc
    static class EnabledWebMvc {
    }

    /** Its files are found for every path, and then there are none below that of the admin. */
    @Configuration
    static class OwnMvcWithFiles extends WebMvcConfigurationSupport {
        @Override
        protected void addResourceHandlers(ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/**").addResourceLocations("classpath:/static/");
        }
    }

    @Test
    public void testThePageOpensNextToAnotherMvcConfiguration() throws Exception {
        for (Class<?> configuration : List.of(EnabledWebMvc.class, OwnMvcConfiguration.class, OwnMvcWithFiles.class)) {
            try (RunningHost app = start(new Class<?>[]{HostApplication.class, configuration}, LENIENT)) {
                assertPageOpens(app, ADMIN);
                assertPageOpens(app, ADMIN + "/");
                assertEquals(404, app.status(ADMIN + "/easy-extension-admin-ui/latest/unknown.js"));
                assertEquals(200, app.status(BUSINESSES));
            }
        }
    }

    @Configuration
    static class Forwards implements WebMvcConfigurer {
        @Override
        public void addViewControllers(ViewControllerRegistry registry) {
            registry.addViewController("/tools/admin/extensions").setViewName("forward:" + ADMIN);
            registry.addViewController("/tools/").setViewName("forward:" + ADMIN + "/");
        }
    }

    @Test
    public void testThePageOpensFromAnAddressThatTheApplicationForwards() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, Forwards.class}, LENIENT, "--server.servlet.context-path=/app")) {
            for (String address : List.of("/app/tools/admin/extensions", "/app/tools/")) {
                assertPageOpens(app, address);
                assertPageOpens(app, "/shop", "", address);
            }
        }
    }

    /** A servlet next to Spring MVC, which may even have the path of the admin for itself. */
    @Configuration
    static class ForwardingServlet {
        @Bean
        ServletRegistrationBean<HttpServlet> tools() {
            ServletRegistrationBean<HttpServlet> registration = new ServletRegistrationBean<>(new HttpServlet() {
                @Override
                protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
                    request.getRequestDispatcher("/mvc" + ADMIN).forward(request, response);
                }
            }, "/t", "/tools/admin", ADMIN, ADMIN + "/");
            registration.setName("tools");
            return registration;
        }
    }

    @Test
    public void testThePageOpensFromAnAddressOutsideOfSpringMvc() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, ForwardingServlet.class}, LENIENT, "--spring.mvc.servlet.path=/mvc",
                "--server.servlet.context-path=/app")) {
            for (String address : List.of("/app/t", "/app/tools/admin", "/app" + ADMIN, "/app" + ADMIN + "/")) {
                assertPageOpens(app, address);
            }
        }
    }

    /** Sends everybody to a page of the application first. */
    static class OwnHome {
        @Bean
        EasyExtensionAdminHome ownHome(EasyExtensionAdminConfigurationProperties properties) {
            return new EasyExtensionAdminHome(properties) {
                @Override
                protected String getViewNameForRequest(HttpServletRequest request) {
                    return "redirect:/notice";
                }
            };
        }
    }

    @Test
    public void testAnApplicationMayLeadSomewhereElse() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, OwnHome.class})) {
            HttpResponse<String> home = app.get(ADMIN);
            assertEquals(302, home.statusCode());
            assertTrue(home.headers().firstValue("Location").orElse("").endsWith("/notice"), home.headers().toString());
        }
    }
}
