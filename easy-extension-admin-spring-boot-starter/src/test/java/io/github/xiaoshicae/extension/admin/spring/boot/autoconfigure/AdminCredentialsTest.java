package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.AdminAuthenticationProvider;
import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.RunningHost.*;
import static org.junit.jupiter.api.Assertions.*;

/** Wherever the username and the password come from, and whenever: once they are configured, the API asks for them. */
public class AdminCredentialsTest {
    private static final Map<String, Object> CREDENTIALS = Map.of(
            "easy-extension.admin.auth.basic.username", "ops", "easy-extension.admin.auth.basic.password", "s3cr3t");

    /** What the client of a configuration center does that loads its values in a post-processor. */
    static class RemoteConfiguration {
        @Bean
        static BeanFactoryPostProcessor remoteValues(ConfigurableEnvironment environment) {
            return beanFactory -> environment.getPropertySources().addFirst(new MapPropertySource("remote", CREDENTIALS));
        }
    }

    /** Its properties are not in the Environment at all. */
    static class PlaceholderConfiguration {
        @Bean
        static PropertySourcesPlaceholderConfigurer placeholderConfigurer() {
            return configurerWith(CREDENTIALS);
        }
    }

    static class PlaceholderConfigurationWithoutTheVariable {
        @Bean
        static PropertySourcesPlaceholderConfigurer placeholderConfigurer() {
            return configurerWith(Map.of("easy-extension.admin.auth.basic.username", "ops",
                    "easy-extension.admin.auth.basic.password", "${ADMIN_PASSWORD_OF_NOBODY}"));
        }
    }

    private static PropertySourcesPlaceholderConfigurer configurerWith(Map<String, Object> values) {
        Properties properties = new Properties();
        properties.putAll(values);
        PropertySourcesPlaceholderConfigurer configurer = new PropertySourcesPlaceholderConfigurer();
        configurer.setProperties(properties);
        return configurer;
    }

    @Test
    public void testCredentialsThatArriveLateAreAskedForAllTheSame() throws Exception {
        for (Class<?> configuration : List.of(RemoteConfiguration.class, PlaceholderConfiguration.class)) {
            try (RunningHost app = start(new Class<?>[]{HostApplication.class, configuration})) {
                assertEquals(401, app.status(BUSINESSES), configuration.getSimpleName());
                assertEquals(401, app.status(BUSINESSES, "Authorization", basic("ops:wrong")), configuration.getSimpleName());
                assertEquals(200, app.status(BUSINESSES, "Authorization", basic("ops:s3cr3t")), configuration.getSimpleName());
            }
            assertEquals(0, LogLines.count("has no authentication of its own", () -> start(new Class<?>[]{HostApplication.class, configuration},
                    "--logging.level.io.github.xiaoshicae=WARN").close()), configuration.getSimpleName());
        }
    }

    /** The application's own way to authenticate, next to credentials that arrive late: both are asked. */
    static class OwnProvider {
        @Bean
        AdminAuthenticationProvider office() {
            return request -> "office".equals(request.getHeader("X-From"));
        }
    }

    @Test
    public void testLateCredentialsJoinTheProvidersOfTheApplication() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, RemoteConfiguration.class, OwnProvider.class})) {
            assertEquals(401, app.status(BUSINESSES, "X-From", "office"));
            assertEquals(401, app.status(BUSINESSES, "Authorization", basic("ops:s3cr3t")));
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("ops:s3cr3t"), "X-From", "office"));
        }
    }

    /**
     * Another auto-configuration may step in when there is no provider yet, and an application may have its own provider
     * injected: to both, built-in authentication that is not configured does not exist.
     */
    @Test
    public void testWithoutCredentialsThereIsNoBuiltInProvider() {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, OwnProvider.class})) {
            assertEquals(List.of("office"), List.of(app.context().getBeanNamesForType(AdminAuthenticationProvider.class)));
        }
    }

    /** An application may ask it as well, e.g. to protect a page of its own with the same credentials. */
    @Test
    public void testWithCredentialsTheBuiltInProviderIsABean() {
        try (RunningHost app = start("--easy-extension.admin.auth.basic.username=ops", "--easy-extension.admin.auth.basic.password=s3cr3t")) {
            assertEquals("Basic realm=\"Easy Extension Admin\"", app.context().getBean(AdminAuthenticationProvider.class).getChallenge());
        }
    }

    /** Spring Boot keeps a placeholder without a value as it is: everyone who read the documentation would know the password. */
    @Test
    public void testAVariableThatIsNotSetFailsTheStartup() {
        String hint = " contains a placeholder that has no value, e.g. because an environment variable is not set. A literal ${ needs a backslash "
                + "in front of it";
        // beans may be created lazily, but not this error
        for (String lazy : List.of("false", "true")) {
            assertEquals("easy-extension.admin.auth.basic.password" + hint, startupFailure("--spring.main.lazy-initialization=" + lazy,
                    "--easy-extension.admin.auth.basic.username=ops", "--easy-extension.admin.auth.basic.password=${ADMIN_PASSWORD_OF_NOBODY}"));
        }
        assertEquals("easy-extension.admin.auth.basic.username" + hint, startupFailure(
                "--easy-extension.admin.auth.basic.username=${ADMIN_USER_OF_NOBODY}", "--easy-extension.admin.auth.basic.password=s3cr3t"));
        // here the Environment does not even know that there is a password
        assertEquals("easy-extension.admin.auth.basic.password" + hint,
                startupFailure(new Class<?>[]{HostApplication.class, PlaceholderConfigurationWithoutTheVariable.class}));
    }

    /** As applications do whose own values contain such texts. The environment then keeps it as well, like the binder. */
    static class LenientEnvironment {
        @Bean
        static BeanFactoryPostProcessor lenient(ConfigurableEnvironment environment) {
            return beanFactory -> environment.setIgnoreUnresolvableNestedPlaceholders(true);
        }
    }

    @Test
    public void testAVariableThatIsNotSetIsNoPasswordInALenientEnvironmentEither() throws Exception {
        Class<?>[] sources = {HostApplication.class, LenientEnvironment.class};
        String username = "--easy-extension.admin.auth.basic.username=ops";
        String message = startupFailure(sources, username, "--easy-extension.admin.auth.basic.password=${ADMIN_PASSWORD_OF_NOBODY}");
        assertTrue(message.startsWith("easy-extension.admin.auth.basic.password contains a placeholder that has no value"), message);
        try (RunningHost app = start(sources, username, "--easy-extension.admin.auth.basic.password=a\\${b}c")) {
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("ops:a${b}c")));
        }
    }

    /** The way to write a password that looks like a placeholder. */
    @Test
    public void testAnEscapedPlaceholderIsMeantLiterally() throws Exception {
        try (RunningHost app = start("--easy-extension.admin.auth.basic.username=ops", "--easy-extension.admin.auth.basic.password=a\\${b}c")) {
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("ops:a${b}c")));
            assertEquals(401, app.status(BUSINESSES, "Authorization", basic("ops:a\\${b}c")));
        }
        assertTrue(startupFailure("--easy-extension.admin.auth.basic.username=ops",
                "--easy-extension.admin.auth.basic.password=\\${b}${ADMIN_PASSWORD_OF_NOBODY}").startsWith("easy-extension.admin.auth.basic.password contains"));
    }

    @Test
    public void testAPlaceholderWithAValueIsThatValue() throws Exception {
        try (RunningHost app = start("--ADMIN_PASSWORD=s3cr3t", "--easy-extension.admin.auth.basic.username=ops",
                "--easy-extension.admin.auth.basic.password=${ADMIN_PASSWORD}")) {
            assertEquals(200, app.status(BUSINESSES, "Authorization", basic("ops:s3cr3t")));
            assertEquals(401, app.status(BUSINESSES, "Authorization", basic("ops:${ADMIN_PASSWORD}")));
        }
    }

    /** A browser only asks for credentials if the header arrives; Tomcat drops headers it cannot write. */
    @Test
    public void testAnyRealmMakesTheBrowserAsk() throws Exception {
        for (String realm : List.of("管理后台", "a \"quoted\" one", "ends with a \\")) {
            try (RunningHost app = start("--easy-extension.admin.auth.basic.username=ops", "--easy-extension.admin.auth.basic.password=s3cr3t",
                    "--easy-extension.admin.auth.basic.realm=" + realm)) {
                String challenge = app.get(BUSINESSES).headers().firstValue("WWW-Authenticate").orElse(null);
                assertNotNull(challenge, realm);
                String sent = new String(challenge.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
                assertEquals("Basic realm=\"" + realm.replace("\\", "\\\\").replace("\"", "\\\"") + "\"", sent);
            }
        }
    }
}
