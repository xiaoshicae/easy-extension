package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.AbilityInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service.ExtensionInfoService;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.MetadataJsonReader;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.SourceCodeReader;
import io.github.xiaoshicae.extension.admin.webfixture.Channel;
import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import io.github.xiaoshicae.extension.admin.webfixture.OwnMvcConfiguration;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ResourceLoader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.RunningHost.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The admin module inside a running application, next to the starter in its default (strict) mode.
 */
public class AdminWebTest {
    private static final String[] BASIC_AUTH = {
            "--easy-extension.admin.auth.basic.username=admin", "--easy-extension.admin.auth.basic.password=s3cr3t"};

    @Test
    public void testNoSpellingOfThePathGetsAroundAuthentication() throws Exception {
        try (RunningHost app = start(BASIC_AUTH)) {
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
        try (RunningHost app = start(with(BASIC_AUTH, "--server.servlet.context-path=/app"))) {
            assertEquals(401, app.status("/app" + BUSINESSES));
            assertEquals(200, app.status("/app" + BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationUnderAServletPath() throws Exception {
        try (RunningHost app = start(with(BASIC_AUTH, "--spring.mvc.servlet.path=/mvc"))) {
            assertEquals(401, app.status("/mvc" + BUSINESSES));
            assertEquals(200, app.status("/mvc" + BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationSurvivesACustomMvcConfiguration() throws Exception {
        String[] args = with(BASIC_AUTH, "--easy-extension.allow-unknown-business=true");
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, OwnMvcConfiguration.class}, args)) {
            assertEquals(401, app.status(BUSINESSES));
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("admin:s3cr3t")));
        }
    }

    @Test
    public void testAuthenticationLeavesTheHostApplicationAlone() throws Exception {
        try (RunningHost app = start(BASIC_AUTH)) {
            assertEquals(200, app.status("/host", "X-Tenant", "known"));
        }
    }

    @Test
    public void testAdminWorksWithoutAMatchingBusinessInStrictMode() throws Exception {
        try (RunningHost app = start()) {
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
            try (RunningHost app = start("--easy-extension.admin.path=" + path)) {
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
        try (RunningHost app = start(with(BASIC_AUTH, "--easy-extension.admin.path=/ops/"))) {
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
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, LocalProperties.class},
                "--easy-extension.allow-unknown-business=true")) {
            assertEquals(200, app.status("/ops/easy-extension-api/businesses"));
            assertEquals(200, app.status("/ops/easy-extension-admin-ui/latest/index.html"));
            assertEquals(404, app.status(BUSINESSES));
        }
    }

    @Test
    public void testFaviconBelongsToTheHostApplication() throws Exception {
        try (RunningHost app = start()) {
            assertEquals("host favicon", app.get("/favicon.ico", "X-Tenant", "known").body().strip());
        }
    }

    private static JsonNode json(HttpResponse<String> response) {
        assertEquals(200, response.statusCode(), response.body());
        JsonNode json = JsonMapper.builder().build().readTree(response.body());
        assertEquals("A00000", json.get("code").asString());
        return json;
    }

    private static List<String> values(JsonNode data, String field) {
        List<String> values = new ArrayList<>();
        data.forEach(element -> values.add(element.get(field).asString()));
        return values;
    }

    /** The fields that the page reads, see typings.d.ts of the frontend. */
    @Test
    public void testTheApiReturnsWhatThePageShows() throws Exception {
        String api = ADMIN + "/easy-extension-api";
        String fixture = HostApplication.class.getPackageName();
        try (RunningHost app = start("--easy-extension.admin.doc-url=https://docs.example", "--easy-extension.admin.extension-point-order=Channel")) {
            HttpResponse<String> answer = app.get(api + "/config-info");
            assertEquals("application/json", answer.headers().firstValue("Content-Type").orElse(null));
            assertDoesNotThrow(() -> Instant.parse(json(answer).get("timestamp").asString()));
            JsonNode config = json(answer).get("data");
            assertEquals("https://docs.example", config.get("docUrl").asString());
            assertEquals("1.2.3-test", config.get("version").asString(), "from the pom.properties that Maven puts into the JAR");

            JsonNode points = json(app.get(api + "/extension-points"));
            assertEquals(2, points.get("total").asInt());
            assertEquals(List.of(fixture + ".Channel", fixture + ".Notice"), values(points.get("data"), "id"));
            JsonNode channel = points.get("data").get(0);
            assertEquals("[\"login\",\"order\"]", channel.get("scenarios").toString());
            assertEquals(2, channel.get("version").asInt());
            assertEquals("Channel", channel.get("classInfo").get("name").asString());
            assertEquals(fixture + ".Channel", channel.get("classInfo").get("fullName").asString());
            assertTrue(channel.get("classInfo").get("sourceCode").asString().contains("interface Channel"), channel.toString());
            assertTrue(channel.get("classInfo").has("comment"));
            assertTrue(channel.get("defaultImplCode").asString().contains("class Mail implements Channel"), channel.toString());
            assertEquals("", points.get("data").get(1).get("defaultImplCode").asString(), "a hook without a default implementation");

            JsonNode sms = json(app.get(api + "/abilities")).get("data").get(0);
            assertEquals("ability.sms", sms.get("code").asString());
            assertEquals("[\"" + fixture + ".Channel\"]", sms.get("implExtensionPoints").toString());
            assertEquals(fixture + ".Sms", sms.get("classInfo").get("fullName").asString());
            assertEquals("Sends a text message.", sms.get("classInfo").get("comment").asString(), "from metadata.json");
            assertEquals("public class Sms { /* as compiled */ }", sms.get("classInfo").get("sourceCode").asString());

            JsonNode known = json(app.get(api + "/businesses")).get("data").get(0);
            assertEquals("biz.known", known.get("code").asString());
            assertEquals(1, known.get("priority").asInt(), "Self is declared after the ability");
            assertEquals("[{\"abilityCode\":\"ability.sms\",\"priority\":0}]", known.get("usedAbilities").toString());
            assertEquals("[\"" + fixture + ".Notice\"]", known.get("implExtensionPoints").toString());
        }
    }

    /** The page does not use these, other tools may. */
    @Test
    public void testTheOtherEndpoints() throws Exception {
        String api = ADMIN + "/easy-extension-api";
        try (RunningHost app = start()) {
            JsonNode param = json(app.get(api + "/matcher-param")).get("data").get("classInfo");
            assertEquals("java.lang.String", param.get("fullName").asString());
            JsonNode defaults = json(app.get(api + "/default-implementation")).get("data").get("classInfos");
            assertEquals(List.of(HostApplication.class.getPackageName() + ".Channel$Mail"), values(defaults, "fullName"));

            assertTrue(json(app.send("POST", api + "/cache/refresh")).get("data").isNull());
            assertEquals(405, app.status(api + "/cache/refresh"), "a GET changes nothing");
        }
    }

    /** Finds another version of a source whenever it looks for one. */
    static class EditedSources {
        @Bean
        SourceCodeReader editedSources(ResourceLoader resourceLoader) {
            AtomicInteger version = new AtomicInteger();
            return new SourceCodeReader(resourceLoader) {
                @Override
                public String readSourceCode(Class<?> clazz) {
                    return clazz == Channel.class ? "/** Version " + version.incrementAndGet() + " */ public interface Channel {}" : "";
                }
            };
        }
    }

    private static String channelComment(RunningHost app) throws Exception {
        return json(app.get(API + "/extension-points")).get("data").get(0).get("classInfo").get("comment").asString();
    }

    @Test
    public void testSourcesAreReadAgainAfterARefresh() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, EditedSources.class}, "--easy-extension.admin.extension-point-order=Channel")) {
            assertEquals("Version 1", channelComment(app));
            assertEquals("Version 1", channelComment(app), "reading and parsing takes a while: once is enough");
            app.send("POST", API + "/cache/refresh");
            assertEquals("Version 2", channelComment(app));
        }
    }

    static class FailingService {
        @Bean
        ExtensionInfoService extensionInfoService(ExtensionContext<?> context, SourceCodeReader sources, MetadataJsonReader metadata,
                                                  EasyExtensionAdminConfigurationProperties properties) {
            return new ExtensionInfoService(context, sources, metadata, properties) {
                @Override
                public List<AbilityInfo> getAllAbilities() {
                    throw new IllegalStateException("cannot read /srv/internal/secret.java");
                }
            };
        }
    }

    @Test
    public void testAnUnexpectedErrorDoesNotRevealDetails() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, FailingService.class},
                "--logging.level." + GlobalExceptionHandler.class.getName() + "=OFF")) {
            HttpResponse<String> response = app.get(ADMIN + "/easy-extension-api/abilities");
            assertEquals(500, response.statusCode());
            assertTrue(response.body().contains("\"msg\":\"Internal server error\""), response.body());
            assertFalse(response.body().contains("secret"), response.body());
        }
    }

    @Test
    public void testListsAreReadPageByPage() throws Exception {
        try (RunningHost app = start()) {
            String points = ADMIN + "/easy-extension-api/extension-points";
            List<String> ids = new ArrayList<>();
            for (int offset = 0; offset < 2; offset++) {
                JsonNode page = json(app.get(points + "?offset=" + offset + "&limit=1"));
                assertEquals(2, page.get("total").asInt());
                ids.addAll(values(page.get("data"), "id"));
            }
            assertEquals(values(json(app.get(points)).get("data"), "id"), ids);
            assertEquals(1, json(app.get(points + "?limit=0")).get("data").size(), "at least one, or the page would never get on");
        }
    }

    @Test
    public void testInvalidPagingIsABadRequest() throws Exception {
        try (RunningHost app = start()) {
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
        try (RunningHost app = start("--easy-extension.admin.auth.basic.username=", "--easy-extension.admin.auth.basic.password=")) {
            assertEquals(200, app.status(BUSINESSES));
        }
    }

    @Test
    public void testHalfConfiguredCredentialsFailTheStartup() {
        assertEquals("password must not be empty", startupFailure("--easy-extension.admin.auth.basic.username=admin"));
        assertEquals("username must not be empty", startupFailure("--easy-extension.admin.auth.basic.password=s3cr3t"));
    }

    /** How often a start with these arguments warns that the admin is open. */
    private static long openAccessWarnings(String... args) {
        return LogLines.count("the admin at [/easy-extension-admin] has no authentication of its own",
                () -> start(with(args, "--logging.level." + EasyExtensionAdminAutoConfiguration.class.getName() + "=WARN")).close());
    }

    /** How often a start with these arguments, and nothing else about the admin, says that it is off. */
    private static long disabledHints(String... args) {
        return LogLines.count("the admin is off. Set easy-extension.admin.enable=true to turn it on", () -> startAsConfigured(
                new Class<?>[]{HostApplication.class}, with(args, "--logging.level." + AdminDisabledHintAutoConfiguration.class.getName() + "=INFO")).close());
    }

    @Test
    public void testTheAdminIsOffByDefault() throws Exception {
        for (String[] args : new String[][]{{}, {"--easy-extension.admin.enable=false"}, {"--easy-extension.admin.enable="},
                BASIC_AUTH, {"--easy-extension.admin.path=/"}}) {
            try (RunningHost app = startAsConfigured(new Class<?>[]{HostApplication.class}, args)) {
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
        try (RunningHost app = start()) {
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
        try (RunningHost app = start()) {
            assertNull(allowedOrigin(app.get(BUSINESSES, "Origin", "https://other.example")));
        }
        try (RunningHost app = start("--easy-extension.admin.allowed-origins=")) {
            assertNull(allowedOrigin(app.get(BUSINESSES, "Origin", "https://other.example")));
        }
        try (RunningHost app = start("--easy-extension.admin.allowed-origins=https://ops.example")) {
            assertEquals("https://ops.example", allowedOrigin(app.get(BUSINESSES, "Origin", "https://ops.example")));
            assertEquals(403, app.status(BUSINESSES, "Origin", "https://other.example"));
        }
    }
}
