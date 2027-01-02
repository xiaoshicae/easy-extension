package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.scanner.ExtensionComponentScanner;
import io.github.xiaoshicae.extension.spring.boot.beannamefixture.Freight;
import io.github.xiaoshicae.extension.spring.boot.beannamefixture.Promotion;
import io.github.xiaoshicae.extension.spring.boot.samenamefixture.a.OrderBusiness;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.SimpleBeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ProviderBeanNameTest {
    private static final String FIXTURES = "io.github.xiaoshicae.extension.spring.boot.samenamefixture";
    private static final String SCOPED_FIXTURES = "io.github.xiaoshicae.extension.spring.boot.scopednamefixture";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withPropertyValues("easy-extension.allow-unknown-business=true");

    @Test
    public void testOnlyTheSecondClassOfTheSameNameGetsItsFullName() {
        SimpleBeanDefinitionRegistry registry = new SimpleBeanDefinitionRegistry();
        ExtensionComponentScanner scanner = new ExtensionComponentScanner(registry);

        scanner.scan(FIXTURES);
        scanner.scan(FIXTURES);

        assertEquals(FIXTURES + ".a.OrderBusiness", registry.getBeanDefinition("orderBusiness").getBeanClassName());
        assertEquals(FIXTURES + ".b.OrderBusiness",
                registry.getBeanDefinition(FIXTURES + ".b.OrderBusiness").getBeanClassName());
    }

    /** The definition of a scoped class is registered under another name, its own name belongs to the proxy. */
    @Test
    public void testClassesOfTheSameNameMayBeScoped() {
        SimpleBeanDefinitionRegistry registry = new SimpleBeanDefinitionRegistry();
        ExtensionComponentScanner scanner = new ExtensionComponentScanner(registry);

        scanner.scan(SCOPED_FIXTURES);
        scanner.scan(SCOPED_FIXTURES);

        assertEquals(SCOPED_FIXTURES + ".a.OrderBusiness", registry.getBeanDefinition("scopedTarget.orderBusiness").getBeanClassName());
        assertEquals(SCOPED_FIXTURES + ".b.OrderBusiness",
                registry.getBeanDefinition("scopedTarget." + SCOPED_FIXTURES + ".b.OrderBusiness").getBeanClassName());
        assertTrue(registry.containsBeanDefinition("orderBusiness"));
        assertTrue(registry.containsBeanDefinition(SCOPED_FIXTURES + ".b.OrderBusiness"));
    }

    @Configuration
    static class OverridingConfiguration {
        @Bean
        OrderBusiness orderBusiness() {
            return new OrderBusiness();
        }
    }

    @Test
    public void testABeanOfTheApplicationStillReplacesTheScannedClass() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(OverridingConfiguration.class);
            context.addBeanFactoryPostProcessor(new BeanDefinitionRegistryPostProcessor() {
                @Override
                public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
                }

                @Override
                public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
                    // after the configuration classes were read, as the starter does
                    new ExtensionComponentScanner((BeanDefinitionRegistry) beanFactory).scan(FIXTURES + ".a");
                }
            });
            context.refresh();

            assertArrayEquals(new String[]{"orderBusiness"}, context.getBeanNamesForType(OrderBusiness.class));
        }
    }

    /** The natural name of the bean is the name of the extension point. */
    @Configuration
    @AutoConfigurationPackage(basePackageClasses = Freight.class)
    static class DefaultNamedLikeItsExtensionPoint {
        @Bean
        @DefaultImplementation
        Freight freight() {
            return () -> 500;
        }
    }

    /** As the clients of Spring Cloud OpenFeign are. */
    @Configuration
    @AutoConfigurationPackage(basePackageClasses = Freight.class)
    static class DefaultNamedByTheFullNameOfItsExtensionPoint {
        @Bean("io.github.xiaoshicae.extension.spring.boot.beannamefixture.Freight")
        @DefaultImplementation
        Freight freight() {
            return () -> 500;
        }
    }

    @Test
    public void testADefaultImplementationMayBeNamedLikeItsExtensionPoint() {
        for (Class<?> configuration : List.of(DefaultNamedLikeItsExtensionPoint.class, DefaultNamedByTheFullNameOfItsExtensionPoint.class)) {
            for (boolean overriding : new boolean[]{false, true}) {
                runner.withAllowBeanDefinitionOverriding(overriding).withUserConfiguration(configuration).run(context -> {
                    assertNull(context.getStartupFailure(), configuration.getSimpleName());
                    assertEquals(500, cents(context, "nobody"));
                    assertEquals(0, cents(context, "promotion"));
                });
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static int cents(ApplicationContext spring, String code) {
        return ((ExtensionContext<String>) spring.getBean(ExtensionContext.class)).resolve(code).first(Freight.class).cents();
    }

    @Configuration
    static class UnrelatedBean {
        @Bean
        Date promotion() {
            return new Date();
        }
    }

    @Configuration
    static class ReplacingBean {
        @Bean
        Promotion promotion() {
            return new Promotion();
        }
    }

    @Configuration
    static class ScopedReplacingBean {
        @Bean
        @Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS)
        Promotion promotion() {
            return new Promotion();
        }
    }

    /** By default Spring refuses to start. An application that allows overriding must learn that a business is missing. */
    @Test
    public void testAnUnrelatedBeanThatTakesThePlaceOfABusinessIsReported() {
        ApplicationContextRunner overriding = runner.withAllowBeanDefinitionOverriding(true).withUserConfiguration(DefaultNamedLikeItsExtensionPoint.class);
        assertEquals(List.of("[Easy Extension] [" + Promotion.class.getName() + "] is not registered: the application has a bean named "
                + "[promotion] already, a [java.util.Date], and that takes its place. Rename one of them if this is not intended"),
                warnings(overriding.withUserConfiguration(UnrelatedBean.class), 500));
        assertEquals(List.of(), warnings(overriding.withUserConfiguration(ReplacingBean.class), 0));
        assertEquals(List.of(), warnings(overriding.withUserConfiguration(ScopedReplacingBean.class), 0));
    }

    private static List<String> warnings(ApplicationContextRunner runner, int promotionCents) {
        Logger logger = (Logger) LoggerFactory.getLogger(ExtensionComponentScanner.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            runner.run(context -> {
                assertNull(context.getStartupFailure());
                assertEquals(promotionCents, cents(context, "promotion"));
            });
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }
}
