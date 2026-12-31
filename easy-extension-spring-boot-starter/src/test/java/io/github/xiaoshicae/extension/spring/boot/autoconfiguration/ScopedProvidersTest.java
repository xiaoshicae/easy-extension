package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.catalog.BusinessInfo;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.scopedfixture.ConfigurationBusiness;
import io.github.xiaoshicae.extension.spring.boot.scopedfixture.ScopedConfig;
import io.github.xiaoshicae.extension.spring.boot.scopedfixture.ScopedConfig.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Abilities, businesses and default implementations in a scope with a proxy ({@code @RefreshScope}, {@code @RequestScope}):
 * the framework calls the proxy, which finds the current instance.
 */
@SuppressWarnings("unchecked")
public class ScopedProvidersTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(ScopedConfig.class);

    @BeforeEach
    public void resetPrice() {
        ScopedConfig.price = "5";
    }

    private static String answers(ExtensionContext<String> context, String code) {
        return context.callWith(code, () -> context.first(Freight.class).freight() + ", " + context.first(Gift.class).gift()
                + ", " + context.first(Tax.class).tax());
    }

    private static void assertRefreshable(ApplicationContextRunner runner) {
        runner.run(spring -> {
            assertNull(spring.getStartupFailure());
            ExtensionContext<String> context = spring.getBean(ExtensionContext.class);
            assertEquals(Set.of(), spring.getBean(RefreshableScope.class).created(), "building the context creates no scoped instance");

            assertEquals("class-proxy 5, gift 5, tax 5", answers(context, "biz.class-proxy"));
            assertEquals("interface-proxy 5, gift 5, tax 5", answers(context, "biz.interface-proxy"));
            assertEquals("default 5, no gift, tax 5", answers(context, "biz.plain"));

            ScopedConfig.price = "7";
            assertEquals("class-proxy 5, gift 5, tax 5", answers(context, "biz.class-proxy"), "nothing changes before the refresh");
            spring.getBean(RefreshableScope.class).refresh();
            assertEquals("class-proxy 7, gift 7, tax 7", answers(context, "biz.class-proxy"));
            assertEquals("interface-proxy 7, gift 7, tax 7", answers(context, "biz.interface-proxy"));
            assertEquals("default 7, no gift, tax 7", answers(context, "biz.plain"));

            // every provider once, as the class the application wrote
            assertEquals(Set.of(ClassProxied.class, InterfaceProxied.class, Plain.class, WithLookup.class, ConfigurationBusiness.class),
                    context.catalog().businesses().stream().map(BusinessInfo::implementationClass).collect(Collectors.toSet()));
            assertEquals(5, context.catalog().businesses().size());
            assertEquals(1, context.catalog().abilities().size());
            assertEquals(GiftAbility.class, context.catalog().abilities().get(0).implementationClass());
            assertEquals(3, context.catalog().defaultImplementations().size());
        });
    }

    @Test
    public void testScopedProvidersFollowTheirScope() {
        assertRefreshable(runner);
    }

    /** Spring Cloud only adds its lock to the proxies that are registered when its scope looks for them. */
    @Test
    public void testTheScopeSeesTheProxiesOfScannedClasses() {
        runner.run(spring -> assertEquals(
                Set.of("tax", "scopedConfig.DefaultFreight", "scopedConfig.GiftAbility", "scopedConfig.ClassProxied", "scopedConfig.InterfaceProxied"),
                spring.getBean(RefreshableScope.class).proxies()));
    }

    @Test
    public void testClassesThatSpringSubclassesAreProviders() {
        runner.withUserConfiguration(ConfigurationBusiness.class).run(spring -> {
            assertNull(spring.getStartupFailure());
            ExtensionContext<String> context = spring.getBean(ExtensionContext.class);
            assertNotEquals(WithLookup.class, spring.getBean(WithLookup.class).getClass());
            assertNotEquals(ConfigurationBusiness.class, spring.getBean(ConfigurationBusiness.class).getClass());
            assertEquals("lookup no gift, no gift, tax 5", answers(context, "biz.lookup"));
            assertEquals("default 5, no gift, tax 5", answers(context, "biz.configuration"));
            assertEquals(5, context.catalog().businesses().size(), "each of them once");
        });
    }

    /** What AOP adds: the instance behind the scoped proxy is a proxy itself. */
    @Configuration
    static class AdvisedTargets {
        @Bean
        static BeanPostProcessor advise() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if (bean.getClass().isAnnotationPresent(Ability.class) || bean.getClass().isAnnotationPresent(Business.class)) {
                        ProxyFactory factory = new ProxyFactory(bean);
                        factory.setProxyTargetClass(true);
                        return factory.getProxy();
                    }
                    return bean;
                }
            };
        }
    }

    @Test
    public void testScopedProvidersMayBeAdvisedAsWell() {
        assertRefreshable(runner.withUserConfiguration(AdvisedTargets.class));
    }
}
