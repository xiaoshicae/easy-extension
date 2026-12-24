package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.EasyExtensionWebAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The HTTP binding accepts a {@code MatcherParamResolver} however its type argument is declared. */
public class WildcardBeanTypesTest {

    @Configuration
    static class LowerBounded {
        @Bean
        MatcherParamResolver<? super String> resolver() {
            return request -> "param";
        }
    }

    @Test
    public void testLowerBoundedWildcardsAreAccepted() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class, EasyExtensionWebAutoConfiguration.class))
                .withUserConfiguration(LowerBounded.class)
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertTrue(context.containsBean("extensionSessionInterceptorConfigurer"));
                });
    }
}
