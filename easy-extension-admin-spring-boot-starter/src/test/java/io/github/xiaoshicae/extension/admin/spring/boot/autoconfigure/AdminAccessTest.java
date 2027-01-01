package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Controller;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.net.Socket;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.RunningHost.*;
import static org.junit.jupiter.api.Assertions.*;

/** The admin shows source code, so without the credentials there must be no way to it. */
public class AdminAccessTest {
    private static final String[] OPS = {"--easy-extension.admin.auth.basic.username=ops", "--easy-extension.admin.auth.basic.password=s3cr3t",
            "--easy-extension.allow-unknown-business=true"};
    private static final String CREDENTIALS = basic("ops:s3cr3t");

    /** As the application maps it, so that an endpoint added later is included. */
    private static Map<String, RequestMethod> endpoints(RunningHost app) {
        Map<String, RequestMethod> endpoints = new TreeMap<>();
        Map<RequestMappingInfo, HandlerMethod> all = app.context().getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class).getHandlerMethods();
        all.forEach((mapping, method) -> {
            if (method.getBeanType() == EasyExtensionAdminAPI.class) {
                mapping.getPatternValues().forEach(path -> endpoints.put(path, mapping.getMethodsCondition().getMethods().iterator().next()));
            }
        });
        return endpoints;
    }

    @Test
    public void testEveryEndpointAsksForCredentials() throws Exception {
        try (RunningHost app = start(OPS)) {
            Map<String, RequestMethod> endpoints = endpoints(app);
            assertTrue(endpoints.size() >= 7 && endpoints.containsValue(RequestMethod.POST), endpoints.toString());
            for (var endpoint : endpoints.entrySet()) {
                List<String> methods = new ArrayList<>(List.of(endpoint.getValue().name()));
                if (endpoint.getValue() == RequestMethod.GET) {
                    methods.add("HEAD");
                }
                for (String method : methods) {
                    assertEquals(401, app.send(method, endpoint.getKey()).statusCode(), method + " " + endpoint.getKey());
                    assertEquals(200, app.send(method, endpoint.getKey(), "Authorization", CREDENTIALS).statusCode(), method + " " + endpoint.getKey());
                }
            }
        }
    }

    /** As an attacker would send it: HTTP clients refuse some of these paths, or clean them up. */
    private static String raw(RunningHost app, String path) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", Integer.parseInt(app.port()))) {
            socket.setSoTimeout(10_000);
            String request = "GET " + path + " HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** An application that forwards to wherever the request says. */
    @Controller
    static class Forwarding {
        @GetMapping("/go")
        String go(@RequestParam("to") String to) {
            return "forward:" + to;
        }
    }

    /** The list of the businesses, and the file with the sources that is next to the directory of the page. */
    @Test
    public void testNoDetourLeadsToTheSources() throws Exception {
        String page = ADMIN + "/easy-extension-admin-ui/";
        List<String> detours = List.of(ADMIN + "//easy-extension-api/businesses", "//easy-extension-admin/easy-extension-api/businesses",
                ADMIN + "/x/../easy-extension-api/businesses", ADMIN + "/%2e/easy-extension-api/businesses", ADMIN + "/;/easy-extension-api/businesses",
                ADMIN + "/..;/easy-extension-admin/easy-extension-api/businesses", ADMIN + "%2feasy-extension-api%2fbusinesses",
                BUSINESSES + "/", BUSINESSES + ";.js", BUSINESSES + ".json", BUSINESSES + "%00", BUSINESSES + "%0a", BUSINESSES + "%20",
                API + "\\businesses", API + "/%62usinesses", BUSINESSES + "?path=" + page, ADMIN.toUpperCase() + "/easy-extension-api/businesses",
                "http://127.0.0.1" + BUSINESSES, "/go?to=" + BUSINESSES, "/go?to=" + BUSINESSES + "%3bx=1",
                page, page + "latest", page + "../metadata.json", page + "..%2fmetadata.json", page + "%2e%2e/metadata.json", page + "%2e%2e%2fmetadata.json",
                page + "..;/metadata.json", page + "latest/../../metadata.json", page + "latest/..%2f..%2fmetadata.json", page + "..%5cmetadata.json",
                page + "..%252fmetadata.json", page + "..%c0%afmetadata.json", "/go?to=" + page + "../metadata.json",
                "/META-INF/easy-extension/metadata.json", "/easy-extension/metadata.json");
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, Forwarding.class}, OPS)) {
            assertTrue(app.get("/go?to=/host").body().contains("host"), "forwards at all");
            for (String detour : detours) {
                String response = raw(app, detour);
                int status = Integer.parseInt(response.substring("HTTP/1.1 ".length(), "HTTP/1.1 ".length() + 3));
                assertTrue(Set.of(400, 401, 404).contains(status), detour + " -> " + status);
                assertFalse(response.contains("sourceCode") || response.contains("biz.known"), detour);
            }
        }
    }

    static class SecondDispatcherServlet {
        @Bean
        ServletRegistrationBean<DispatcherServlet> second(WebApplicationContext context) {
            ServletRegistrationBean<DispatcherServlet> registration = new ServletRegistrationBean<>(new DispatcherServlet(context), "/second/*");
            registration.setName("second");
            return registration;
        }
    }

    /** What {@code spring.mvc.pathmatch.matching-strategy=ant_path_matcher} did, a value that Spring Boot 4.2 does not know any more. */
    static class OldPathMatching implements WebMvcConfigurer {
        @Override
        @SuppressWarnings("removal")
        public void configurePathMatch(PathMatchConfigurer configurer) {
            configurer.setPathMatcher(new AntPathMatcher());
        }
    }

    @Test
    public void testOtherWaysToSetUpSpringMvc() throws Exception {
        assertOnlyCredentialsOpenTheApi(new Class<?>[]{HostApplication.class, SecondDispatcherServlet.class, OldPathMatching.class}, OPS);
        for (String option : List.of("--spring.main.lazy-initialization=true", "--spring.web.resources.add-mappings=false")) {
            assertOnlyCredentialsOpenTheApi(new Class<?>[]{HostApplication.class, SecondDispatcherServlet.class}, with(OPS, option));
        }
    }

    private static void assertOnlyCredentialsOpenTheApi(Class<?>[] sources, String[] args) throws Exception {
        String setup = List.of(sources) + " " + List.of(args);
        try (RunningHost app = start(sources, args)) {
            assertEquals(401, app.status(BUSINESSES), setup);
            assertEquals(401, app.status("/second" + BUSINESSES), setup);
            assertEquals(200, app.status(BUSINESSES, "Authorization", CREDENTIALS), setup);
            assertEquals(302, app.status(ADMIN), setup);
            assertEquals(200, app.status(PAGE), setup);
        }
    }

    /** The page of another site: the browser asks first, without credentials, and has to be able to read a 401. */
    @Test
    public void testAnAllowedSiteMayAskForCredentials() throws Exception {
        String site = "https://ops.example";
        try (RunningHost app = start(with(OPS, "--easy-extension.admin.allowed-origins=" + site))) {
            HttpResponse<String> question = app.send("OPTIONS", BUSINESSES, "Origin", site,
                    "Access-Control-Request-Method", "GET", "Access-Control-Request-Headers", "authorization");
            assertEquals(200, question.statusCode());
            assertEquals("authorization", question.headers().firstValue("Access-Control-Allow-Headers").orElse(null));

            HttpResponse<String> denied = app.get(BUSINESSES, "Origin", site);
            assertEquals(401, denied.statusCode());
            assertEquals(site, denied.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
            assertEquals(200, app.status(BUSINESSES, "Origin", site, "Authorization", CREDENTIALS));

            assertEquals(403, app.send("OPTIONS", BUSINESSES, "Origin", "https://other.example", "Access-Control-Request-Method", "GET").statusCode());
            assertEquals(403, app.status(BUSINESSES, "Origin", "https://other.example", "Authorization", CREDENTIALS));
        }
    }

    /** Nothing that could answer a request, and nothing that could change how the application answers. */
    @Test
    public void testAnAdminThatIsOffLeavesAtMostAHint() {
        Set<String> hint = Set.of("easyExtensionAdminDisabledHint", AdminDisabledHintAutoConfiguration.class.getName());
        Map.of("false", Set.of(), "yes", hint, "", hint).forEach((value, expected) -> {
            try (RunningHost app = start("--easy-extension.admin.enable=" + value)) {
                Set<String> beans = new TreeSet<>();
                for (String name : app.context().getBeanDefinitionNames()) {
                    Class<?> type = app.context().getType(name);
                    if (name.startsWith("easyExtensionAdmin") || type != null && type.getName().startsWith(EasyExtensionAdminAPI.class.getPackageName())) {
                        beans.add(name);
                    }
                }
                assertEquals(expected, beans, "enable=" + value);
            }
        });
    }
}
