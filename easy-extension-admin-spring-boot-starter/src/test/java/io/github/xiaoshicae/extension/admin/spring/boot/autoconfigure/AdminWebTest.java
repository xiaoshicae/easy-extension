package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import io.github.xiaoshicae.extension.admin.webfixture.OwnMvcConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The admin module inside a running application, next to the starter in its default (strict) mode.
 */
public class AdminWebTest {
    private static final String ADMIN = "/easy-extension-admin";
    private static final String BUSINESSES = ADMIN + "/easy-extension-api/businesses";
    private static final String[] BASIC_AUTH = {
            "--easy-extension.admin.auth.basic.username=admin", "--easy-extension.admin.auth.basic.password=s3cr3t"};

    /** A running application; requests carry no credentials and no tenant unless given as header name/value pairs. */
    private record Running(ConfigurableApplicationContext context) implements AutoCloseable {
        String port() {
            return context.getEnvironment().getProperty("local.server.port");
        }

        HttpResponse<String> get(String path, String... headers) throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port() + path));
            if (headers.length > 0) {
                request.headers(headers);
            }
            return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
        }

        int status(String path, String... headers) throws Exception {
            return get(path, headers).statusCode();
        }

        @Override
        public void close() {
            context.close();
        }
    }

    private static Running start(String... args) {
        return start(new Class<?>[]{HostApplication.class}, args);
    }

    /** The admin is on, unless the arguments say something about it themselves. */
    private static Running start(Class<?>[] sources, String... args) {
        List<String> all = new ArrayList<>(List.of(args));
        if (all.stream().noneMatch(arg -> arg.startsWith("--easy-extension.admin.enable"))) {
            all.add("--easy-extension.admin.enable=true");
        }
        return startAsConfigured(sources, all.toArray(String[]::new));
    }

    private static Running startAsConfigured(Class<?>[] sources, String... args) {
        List<String> all = new ArrayList<>(List.of(args));
        // not all addresses: another program may use the same port on 127.0.0.1, and would answer the requests
        all.addAll(List.of("--server.address=127.0.0.1", "--server.port=0", "--spring.main.banner-mode=off", "--logging.level.root=ERROR"));
        return new Running(new SpringApplication(sources).run(all.toArray(String[]::new)));
    }

    private static String[] with(String[] args, String more) {
        List<String> all = new ArrayList<>(List.of(args));
        all.add(more);
        return all.toArray(String[]::new);
    }

    private static String basic(String credentials) {
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private static String startupFailure(String... args) {
        Throwable cause = assertThrows(Exception.class, () -> start(args).close());
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage();
    }

    @Test
    public void testNoSpellingOfThePathGetsAroundAuthentication() throws Exception {
        try (Running app = start(BASIC_AUTH)) {
            for (String path : List.of(BUSINESSES, "/easy-extension-admin;x=1/easy-extension-api/businesses",
                    "/%65asy-extension-admin/easy-extension-api/businesses", ADMIN + "/easy-extension-api;/businesses")) {
                assertEquals(401, app.status(path), path);
            }
            assertEquals("Basic realm=\"Easy Extension Admin\"",
                    app.get(BUSINESSES).headers().firstValue("WWW-Authenticate").orElse(null));
            assertEquals(401, app.status(BUSINESSES, "Authorization", basic("admin:wrong")));
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationUnderAContextPath() throws Exception {
        try (Running app = start(with(BASIC_AUTH, "--server.servlet.context-path=/app"))) {
            assertEquals(401, app.status("/app" + BUSINESSES));
            assertEquals(200, app.status("/app" + BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationUnderAServletPath() throws Exception {
        try (Running app = start(with(BASIC_AUTH, "--spring.mvc.servlet.path=/mvc"))) {
            assertEquals(401, app.status("/mvc" + BUSINESSES));
            assertEquals(200, app.status("/mvc" + BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationSurvivesACustomMvcConfiguration() throws Exception {
        String[] args = with(BASIC_AUTH, "--easy-extension.allow-unknown-business=true");
        try (Running app = start(new Class<?>[]{HostApplication.class, OwnMvcConfiguration.class}, args)) {
            assertEquals(401, app.status(BUSINESSES));
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationLeavesTheHostApplicationAlone() throws Exception {
        try (Running app = start(BASIC_AUTH)) {
            assertEquals(200, app.status("/host", "X-Tenant", "known"));
        }
    }

    @Test
    public void testAdminWorksWithoutAMatchingBusinessInStrictMode() throws Exception {
        try (Running app = start()) {
            assertEquals(302, app.status(ADMIN));
            assertEquals(200, app.status(ADMIN + "/easy-extension-admin-ui/latest/index.html"));
            assertEquals(200, app.status(BUSINESSES));
            // everything else is still bound, also the host's own endpoints below the admin path
            assertEquals(500, app.status("/host"));
            assertEquals(500, app.status(ADMIN + "/host"));
        }
    }

    @Test
    public void testAdminWorksUnderACustomPath() throws Exception {
        for (String path : List.of("/ops", "ops", "/ops/", "ops//")) {
            try (Running app = start("--easy-extension.admin.path=" + path)) {
                for (String home : List.of("/ops", "/ops/")) {
                    HttpResponse<String> response = app.get(home);
                    // Tomcat answers with an absolute address before Spring Boot 4.2 and with a relative one since then
                    URI target = response.uri().resolve(response.headers().firstValue("Location").orElse(""));
                    assertEquals("http://127.0.0.1:" + app.port() + "/ops/easy-extension-admin-ui/latest/index.html",
                            target.toString(), path + " " + home);
                }
                assertEquals(200, app.status("/ops/easy-extension-api/businesses"), path);
                assertEquals(200, app.status("/ops/easy-extension-admin-ui/latest/index.html"), path);
            }
        }
    }

    @Test
    public void testAuthenticationUnderAPathWithATrailingSlash() throws Exception {
        try (Running app = start(with(BASIC_AUTH, "--easy-extension.admin.path=/ops/"))) {
            assertEquals(401, app.status("/ops/easy-extension-api/businesses"));
            assertEquals(200, app.status("/ops/easy-extension-api/businesses", "Authorization", basic("admin:s3cr3t")));
        }
    }

    /** Its local properties are visible to placeholders and configuration properties, but not to the Environment. */
    static class LocalProperties {
        @Bean
        static PropertySourcesPlaceholderConfigurer placeholderConfigurer() {
            Properties properties = new Properties();
            properties.setProperty("easy-extension.admin.path", "/ops/");
            PropertySourcesPlaceholderConfigurer configurer = new PropertySourcesPlaceholderConfigurer();
            configurer.setProperties(properties);
            return configurer;
        }
    }

    @Test
    public void testThePathMayComeFromAPlaceholderConfigurer() throws Exception {
        try (Running app = start(new Class<?>[]{HostApplication.class, LocalProperties.class},
                "--easy-extension.allow-unknown-business=true")) {
            assertEquals(200, app.status("/ops/easy-extension-api/businesses"));
            assertEquals(200, app.status("/ops/easy-extension-admin-ui/latest/index.html"));
            assertEquals(404, app.status(BUSINESSES));
        }
    }

    @Test
    public void testFaviconBelongsToTheHostApplication() throws Exception {
        try (Running app = start()) {
            assertEquals("host favicon", app.get("/favicon.ico", "X-Tenant", "known").body().strip());
        }
    }

    @Test
    public void testInvalidPagingIsABadRequest() throws Exception {
        try (Running app = start()) {
            HttpResponse<String> negative = app.get(BUSINESSES + "?offset=-1");
            assertEquals(400, negative.statusCode());
            assertTrue(negative.body().contains("offset should not be negative"), negative.body());

            HttpResponse<String> notANumber = app.get(BUSINESSES + "?offset=abc");
            assertEquals(400, notANumber.statusCode());
            assertTrue(notANumber.body().contains("invalid value for parameter offset"), notANumber.body());

            HttpResponse<String> beyondTheEnd = app.get(BUSINESSES + "?offset=1000");
            assertEquals(200, beyondTheEnd.statusCode());
            assertTrue(beyondTheEnd.body().contains("\"data\":[]"), beyondTheEnd.body());
        }
    }

    @Test
    public void testBlankCredentialsDisableBasicAuthentication() throws Exception {
        try (Running app = start("--easy-extension.admin.auth.basic.username=", "--easy-extension.admin.auth.basic.password=")) {
            assertEquals(200, app.status(BUSINESSES));
        }
    }

    @Test
    public void testHalfConfiguredCredentialsFailTheStartup() {
        assertEquals("password must not be empty", startupFailure("--easy-extension.admin.auth.basic.username=admin"));
        assertEquals("username must not be empty", startupFailure("--easy-extension.admin.auth.basic.password=s3cr3t"));
    }

    /** How many lines with this text the action logs. */
    private static long logged(String text, Runnable action) {
        // Spring Boot resets logback while starting, which drops appenders: read the console instead
        PrintStream console = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            action.run();
        } finally {
            System.setOut(console);
        }
        return captured.toString(StandardCharsets.UTF_8).lines().filter(line -> line.contains(text)).count();
    }

    /** How often a start with these arguments warns that the admin is open. */
    private static long openAccessWarnings(String... args) {
        return logged("the admin at [/easy-extension-admin] has no authentication of its own",
                () -> start(with(args, "--logging.level." + EasyExtensionAdminAutoConfiguration.class.getName() + "=WARN")).close());
    }

    /** How often a start with these arguments, and nothing else about the admin, says that it is off. */
    private static long disabledHints(String... args) {
        return logged("the admin is off. Set easy-extension.admin.enable=true to turn it on", () -> startAsConfigured(
                new Class<?>[]{HostApplication.class}, with(args, "--logging.level." + AdminDisabledHintAutoConfiguration.class.getName() + "=INFO")).close());
    }

    @Test
    public void testTheAdminIsOffByDefault() throws Exception {
        for (String[] args : new String[][]{{}, {"--easy-extension.admin.enable=false"}, {"--easy-extension.admin.enable="},
                BASIC_AUTH, {"--easy-extension.admin.path=/"}}) {
            try (Running app = startAsConfigured(new Class<?>[]{HostApplication.class}, args)) {
                for (String path : List.of(ADMIN, ADMIN + "/", BUSINESSES, ADMIN + "/easy-extension-admin-ui/latest/index.html",
                        "/webjars/easy-extension-admin-ui/latest/index.html", "/easy-extension/admin-ui/latest/index.html")) {
                    assertEquals(404, app.status(path), path);
                }
                assertEquals(200, app.status("/host", "X-Tenant", "known"));
                assertEquals("home", app.get("/", "X-Tenant", "known").body(), "bound, also if the unused path of the admin is /");
            }
        }
    }

    @Test
    public void testAnAdminThatIsOffIsReportedUnlessThatWasAskedFor() {
        assertEquals(1, disabledHints());
        assertEquals(1, disabledHints("--spring.main.lazy-initialization=true"));
        assertEquals(1, disabledHints("--easy-extension.admin.enable=yes"), "only true turns it on");
        assertEquals(0, disabledHints("--easy-extension.admin.enable=false"));
        assertEquals(0, disabledHints("--spring.autoconfigure.exclude=" + EasyExtensionAdminAutoConfiguration.class.getName()));
        assertEquals(0, disabledHints("--easy-extension.admin.enable=true"));
    }

    @Test
    public void testTheUiIsOnlyServedBelowTheAdminPath() throws Exception {
        try (Running app = start()) {
            assertEquals(200, app.status(ADMIN + "/easy-extension-admin-ui/latest/index.html"));
            assertEquals(200, app.status(ADMIN + "/easy-extension-admin-ui/latest/scripts/loading.js"));
            assertEquals(404, app.status("/webjars/easy-extension-admin-ui/latest/index.html"));
        }
    }

    @Test
    public void testTheRootOfTheApplicationIsNoAdminPath() {
        for (String root : List.of("/", "//")) {
            assertEquals("Admin path must not be the root of the application, use e.g. /easy-extension-admin",
                    startupFailure("--easy-extension.admin.path=" + root));
        }
    }

    @Test
    public void testAnOpenAdminIsReportedAtStartup() {
        assertEquals(1, openAccessWarnings());
        assertEquals(1, openAccessWarnings("--spring.main.lazy-initialization=true"));
        assertEquals(0, openAccessWarnings(BASIC_AUTH));
        assertEquals(0, openAccessWarnings("--easy-extension.admin.enable=false"));
    }

    private static String allowedOrigin(HttpResponse<String> response) {
        return response.headers().firstValue("Access-Control-Allow-Origin").orElse(null);
    }

    @Test
    public void testOtherSitesCannotReadTheApiUnlessAllowed() throws Exception {
        try (Running app = start()) {
            assertNull(allowedOrigin(app.get(BUSINESSES, "Origin", "https://other.example")));
        }
        try (Running app = start("--easy-extension.admin.allowed-origins=")) {
            assertNull(allowedOrigin(app.get(BUSINESSES, "Origin", "https://other.example")));
        }
        try (Running app = start("--easy-extension.admin.allowed-origins=https://ops.example")) {
            assertEquals("https://ops.example", allowedOrigin(app.get(BUSINESSES, "Origin", "https://ops.example")));
            assertEquals(403, app.status(BUSINESSES, "Origin", "https://other.example"));
        }
    }
}
