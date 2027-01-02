package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.support.AutowireCandidateResolver;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.core.Ordered;
import org.springframework.core.PriorityOrdered;

/**
 * Installs the {@code @ExtensionInject} autowire candidate resolver on the bean factory, replacing Spring's
 * standard resolver, or the one of Spring Data. Any other one (set by the application or some other framework) is left alone.
 * <p>Internal infrastructure registered by the auto-configuration; not intended for direct use.</p>
 */
public class ExtensionInjectAutowireCandidateResolverInstaller implements BeanFactoryPostProcessor, PriorityOrdered, SmartInitializingSingleton {
    private static final Logger logger = LoggerFactory.getLogger(ExtensionInjectAutowireCandidateResolverInstaller.class);
    private ExtensionInjectAutowireCandidateResolver resolver;

    /** First: others configure the resolver they find, e.g. a {@code CustomAutowireConfigurer} adds qualifier types. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        if (!(beanFactory instanceof DefaultListableBeanFactory listableBeanFactory)) {
            return;
        }
        AutowireCandidateResolver current = listableBeanFactory.getAutowireCandidateResolver();
        if (current instanceof ExtensionInjectAutowireCandidateResolver) {
            return;
        }
        if (!isReplaceable(current.getClass())) {
            logger.warn("AutowireCandidateResolver {} is not replaced: @ExtensionInject on constructor/method parameters " +
                    "will not resolve to the session-aware extension proxies (fields are not affected)", current.getClass().getName());
            return;
        }
        resolver = new ExtensionInjectAutowireCandidateResolver(current);
        listableBeanFactory.setAutowireCandidateResolver(resolver);
    }

    /**
     * Spring Data has its own resolver for repositories that are created lazily or in the background
     * ({@code spring.data.jpa.repositories.bootstrap-mode}). It differs from the standard one only in what it injects lazily.
     */
    private static boolean isReplaceable(Class<? extends AutowireCandidateResolver> type) {
        return type == ContextAnnotationAutowireCandidateResolver.class || type.getName().startsWith("org.springframework.data.");
    }

    @Override
    public void afterSingletonsInstantiated() {
        if (resolver != null) {
            resolver.failIfRefused();
        }
    }
}
