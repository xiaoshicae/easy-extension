package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.AdminAuthenticationProvider;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.BasicAuthAdminAuthenticationProvider;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties.Basic;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * HTTP Basic authentication with the credentials of {@code easy-extension.admin.auth.basic}.
 */
final class BuiltInAuthentication {
    private static final String PREFIX = "easy-extension.admin.auth.basic";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{.+}");

    private BuiltInAuthentication() {
    }

    /** Whether the credentials are known when the bean definitions are read; they may still arrive later, see {@link #complete}. */
    static class Configured implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            // bound, not read: a placeholder without a value is no reason to fail here, the build may not know the value
            return Binder.get(context.getEnvironment()).bind(PREFIX, Basic.class).map(BuiltInAuthentication::isConfigured).orElse(false);
        }
    }

    private static boolean isConfigured(Basic basic) {
        return !basic.getUsername().isEmpty() || !basic.getPassword().isEmpty();
    }

    static BasicAuthAdminAuthenticationProvider provider(EasyExtensionAdminConfigurationProperties properties) {
        Basic basic = properties.getAuth().getBasic();
        return new BasicAuthAdminAuthenticationProvider(basic.getUsername(), basic.getPassword(), basic.getRealm());
    }

    /** Spring Boot keeps a placeholder that has no value as it is, so the password would be a text that is no secret. */
    private static void checkPlaceholders(String property, String value, Environment environment) {
        String name = PREFIX + "." + property;
        if (PLACEHOLDER.matcher(value).find() && !isMeantLiterally(name, value, environment)) {
            throw new IllegalStateException(name + " contains a placeholder that has no value, e.g. because an environment variable is not "
                    + "set. A literal ${ needs a backslash in front of it");
        }
    }

    /** Whether the placeholder is escaped. Only then can what was configured be resolved without accepting one that has no value. */
    private static boolean isMeantLiterally(String name, String value, Environment environment) {
        String configured = new Binder(ConfigurationPropertySources.get(environment)).bind(name, String.class).orElse("");
        try {
            return value.equals(environment.resolveRequiredPlaceholders(configured));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * The provider beans, and the built-in provider if its credentials arrived after {@link Configured} was evaluated: a
     * post-processor may load them, and for an application that is processed ahead of time the build evaluates the
     * conditions, without the credentials of the environment it will run in.
     */
    static List<AdminAuthenticationProvider> complete(List<AdminAuthenticationProvider> beans,
                                                      EasyExtensionAdminConfigurationProperties properties, Environment environment) {
        Basic basic = properties.getAuth().getBasic();
        checkPlaceholders("username", basic.getUsername(), environment);
        checkPlaceholders("password", basic.getPassword(), environment);
        if (!isConfigured(basic) || beans.stream().anyMatch(BasicAuthAdminAuthenticationProvider.class::isInstance)) {
            return beans;
        }
        return Stream.concat(beans.stream(), Stream.of(provider(properties))).toList();
    }
}
