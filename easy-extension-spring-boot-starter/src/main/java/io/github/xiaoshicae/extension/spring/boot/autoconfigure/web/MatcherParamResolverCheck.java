package io.github.xiaoshicae.extension.spring.boot.autoconfigure.web;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.ResolvableType;
import org.springframework.util.ClassUtils;
import org.springframework.web.servlet.config.annotation.DelegatingWebMvcConfiguration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurationSupport;

import java.lang.reflect.Modifier;
import java.lang.reflect.WildcardType;

/**
 * Warns at startup if the {@link MatcherParamResolver} bean cannot have its effect:
 * <ul>
 *   <li>The application extends {@link WebMvcConfigurationSupport} itself. That takes the place of Spring Boot's
 *   configuration, which is what asks the {@code WebMvcConfigurer} beans, so the interceptor is not registered. An
 *   {@link ExtensionSessionInterceptor} bean says that the application takes care of it.</li>
 *   <li>What the bean returns can never be what a business matches on. Every business is asked about every request, so no
 *   request can be bound then: each fails with a {@link ClassCastException}, which does not name the cause. Abilities do not
 *   count, because they are only asked once a business that mounts them matched. Neither do types that are not declared, or
 *   wide enough for the right object.</li>
 * </ul>
 */
final class MatcherParamResolverCheck implements SmartInitializingSingleton {
    private static final Logger logger = LoggerFactory.getLogger(MatcherParamResolverCheck.class);

    private final ConfigurableListableBeanFactory beanFactory;

    MatcherParamResolverCheck(ConfigurableListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    @Override
    public void afterSingletonsInstantiated() {
        checkThatConfigurersAreAsked();
        checkReturnedType();
    }

    private void checkThatConfigurersAreAsked() {
        String[] own = beanNames(WebMvcConfigurationSupport.class);
        if (own.length > 0 && beanNames(DelegatingWebMvcConfiguration.class).length == 0 && beanNames(ExtensionSessionInterceptor.class).length == 0) {
            logger.warn("[Easy Extension] HTTP requests are not bound to a business by the starter: [{}] extends "
                    + "WebMvcConfigurationSupport, and then Spring MVC ignores all WebMvcConfigurer beans, including the one that "
                    + "registers the ExtensionSessionInterceptor. Implement WebMvcConfigurer instead, or register an "
                    + "ExtensionSessionInterceptor in addInterceptors of that class; declare it as a bean to end this warning",
                    ClassUtils.getUserClass(beanFactory.getType(own[0])).getName());
        }
    }

    /** Without creating any of them. */
    private String[] beanNames(Class<?> type) {
        return beanFactory.getBeanNamesForType(type, false, false);
    }

    private void checkReturnedType() {
        Class<?> returned = returnedType();
        if (returned == null) {
            return;
        }
        for (String name : beanFactory.getBeanNamesForAnnotation(Business.class)) {
            Class<?> type = beanFactory.getType(name);
            Class<?> business = type == null ? Object.class : ClassUtils.getUserClass(type);
            Class<?> matchedOn = ResolvableType.forClass(business).as(Matcher.class).resolveGeneric();
            if (matchedOn != null && !fits(returned, matchedOn)) {
                logger.warn("[Easy Extension] HTTP requests cannot be bound: the MatcherParamResolver bean returns [{}], but business [{}] "
                        + "matches on [{}], which fails with a ClassCastException. Use the same type for both",
                        returned.getName(), business.getName(), matchedOn.getName());
                return;
            }
        }
    }

    /**
     * From the bean definition: a lambda does not know its type argument, and a lazy bean must not be created for this.
     * {@code null} if the definition says nothing certain.
     */
    private Class<?> returnedType() {
        String[] names = beanNames(MatcherParamResolver.class);
        for (String name : names) {
            if (beanFactory.containsBeanDefinition(name) && (names.length == 1 || beanFactory.getMergedBeanDefinition(name).isPrimary())) {
                ResolvableType argument = beanFactory.getMergedBeanDefinition(name).getResolvableType()
                        .as(MatcherParamResolver.class).getGeneric();
                return argument.getType() instanceof WildcardType ? null : argument.resolve();
            }
        }
        return null;
    }

    private static boolean fits(Class<?> returned, Class<?> matchedOn) {
        return returned.isAssignableFrom(matchedOn) || matchedOn.isAssignableFrom(returned)
                // a subclass may add the interface
                || returned.isInterface() && !Modifier.isFinal(matchedOn.getModifiers())
                || matchedOn.isInterface() && !Modifier.isFinal(returned.getModifiers())
                // always null, which every type accepts: requests without an identity, answered by the defaults
                || returned == Void.class;
    }
}
