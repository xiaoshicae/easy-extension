package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.AnnotationBeanNameGenerator;
import org.springframework.context.annotation.ScannedGenericBeanDefinition;

/**
 * Bean names of abilities, businesses and default implementations: the usual short name, or the full class name when a
 * scanned class of another package already took the short one.
 */
public class ProviderBeanNameGenerator extends AnnotationBeanNameGenerator {

    @Override
    protected String buildDefaultBeanName(BeanDefinition definition, BeanDefinitionRegistry registry) {
        String shortName = super.buildDefaultBeanName(definition, registry);
        // a bean the application declared under that name is meant to replace the scanned one: leave that to Spring
        boolean taken = registry.containsBeanDefinition(shortName)
                && registry.getBeanDefinition(shortName) instanceof ScannedGenericBeanDefinition
                && !definition.getBeanClassName().equals(registry.getBeanDefinition(shortName).getBeanClassName());
        return taken ? definition.getBeanClassName() : shortName;
    }
}
