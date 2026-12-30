package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.scanner.ExtensionComponentScanner;
import io.github.xiaoshicae.extension.spring.boot.samenamefixture.a.OrderBusiness;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.SimpleBeanDefinitionRegistry;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.*;

public class ProviderBeanNameTest {
    private static final String FIXTURES = "io.github.xiaoshicae.extension.spring.boot.samenamefixture";
    private static final String SCOPED_FIXTURES = "io.github.xiaoshicae.extension.spring.boot.scopednamefixture";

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
}
