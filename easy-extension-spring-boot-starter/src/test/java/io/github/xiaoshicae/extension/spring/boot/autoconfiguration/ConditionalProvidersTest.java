package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.catalog.AbilityInfo;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.conditionalfixture.ConditionalConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code @Profile} and {@code @Conditional...} on abilities, businesses and default implementations follow the
 * configuration of the application, as they do on any other component.
 */
public class ConditionalProvidersTest {

    private static Set<String> abilities(String... properties) {
        Set<String> codes = new HashSet<>();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
                .withUserConfiguration(ConditionalConfig.class)
                .withPropertyValues(properties)
                .run(context -> {
                    ExtensionContext<?> extensionContext = context.getBean(ExtensionContext.class);
                    extensionContext.catalog().abilities().stream().map(AbilityInfo::code).forEach(codes::add);
                });
        return codes;
    }

    @Test
    public void testProfilesOfTheApplicationDecide() {
        assertEquals(Set.of("not-prod"), abilities());
        assertEquals(Set.of("prod"), abilities("spring.profiles.active=prod"));
    }

    @Test
    public void testPropertiesOfTheApplicationDecide() {
        assertEquals(Set.of("not-prod", "feature"), abilities("feature.enabled=true"));
    }
}
