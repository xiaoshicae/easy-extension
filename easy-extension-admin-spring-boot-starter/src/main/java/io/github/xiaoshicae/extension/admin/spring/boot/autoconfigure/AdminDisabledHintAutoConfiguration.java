package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Says once at startup why the admin is not there although the dependency is, unless it was turned off on purpose.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Conditional(AdminDisabledHintAutoConfiguration.NeitherOnNorOff.class)
class AdminDisabledHintAutoConfiguration {
    private static final Logger logger = LoggerFactory.getLogger(AdminDisabledHintAutoConfiguration.class);

    /** Not lazy, whatever {@code spring.main.lazy-initialization} says: the callback only runs for singletons instantiated at startup. */
    @Bean
    @Lazy(false)
    SmartInitializingSingleton easyExtensionAdminDisabledHint() {
        return () -> logger.info("[Easy Extension] the admin is off. Set easy-extension.admin.enable=true to turn it on: it shows source "
                + "code, so protect it with easy-extension.admin.auth.basic.username and password, or an AdminAuthenticationProvider bean. "
                + "Set it to false to end this message");
    }

    /** The property is missing, or has a value such as {@code yes} that does not turn the admin on. */
    static class NeitherOnNorOff implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String value = context.getEnvironment().getProperty("easy-extension.admin.enable");
            return !"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)
                    // excluding the auto-configuration is another way to turn the admin off on purpose
                    && !ConditionEvaluationReport.get(context.getBeanFactory()).getExclusions()
                    .contains(EasyExtensionAdminAutoConfiguration.class.getName());
        }
    }
}
