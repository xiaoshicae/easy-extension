package io.github.xiaoshicae.extension.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import org.springframework.aop.scope.ScopedProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.annotation.MergedAnnotations.SearchStrategy;
import org.springframework.util.ClassUtils;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the beans that are abilities, businesses and default implementations.
 * <p>
 * Spring also finds the annotation of a superclass, e.g. if a business extends the default implementation to change one of
 * its methods. Here a class is what its own annotation says; only a class without one is what its superclass is.
 * </p>
 */
final class ProviderBeans {
    private static final List<Class<? extends Annotation>> ANNOTATIONS = List.of(Ability.class, Business.class, DefaultImplementation.class);

    private final ListableBeanFactory beanFactory;

    ProviderBeans(ListableBeanFactory beanFactory) {
        // an application context does not tell how its beans are defined
        this.beanFactory = beanFactory instanceof ConfigurableApplicationContext context ? context.getBeanFactory() : beanFactory;
    }

    /**
     * A bean that Spring finds by one of the annotations.
     *
     * @param userClass     for a Spring proxy (AOP, CGLIB) the class behind it, which is where the annotations are read from
     * @param inheritedFrom empty if the bean is what the annotation says. If it only inherits that, and is something else itself:
     *                      the nearest types above it that are what the annotation says
     */
    record Provider(Object bean, Class<?> userClass, Set<Class<?>> inheritedFrom) {
    }

    /** The beans that are what the annotation says. */
    List<Provider> annotated(Class<? extends Annotation> annotation) {
        return found(annotation).stream().filter(provider -> provider.inheritedFrom().isEmpty()).toList();
    }

    /**
     * All beans that Spring finds by the annotation. A scoped bean ({@code @RefreshScope}, ...) consists of a proxy and its
     * current target: only the proxy counts, it finds the target of the moment on every call.
     */
    List<Provider> found(Class<? extends Annotation> annotation) {
        Set<String> names = new LinkedHashSet<>();
        for (String name : beanFactory.getBeanNamesForAnnotation(annotation)) {
            // with a proxy of the interfaces only the target carries the annotation
            names.add(ScopedProxyUtils.isScopedTarget(name) ? ScopedProxyUtils.getOriginalBeanName(name) : name);
        }
        List<Provider> providers = new ArrayList<>();
        for (String name : names) {
            Object bean = beanFactory.getBean(name);
            if (!isNullBean(bean)) {
                Class<?> userClass = ClassUtils.getUserClass(AopUtils.getTargetClass(bean));
                providers.add(new Provider(bean, userClass, isSomethingElse(name, userClass, annotation) ? inheritedFrom(userClass, annotation) : Set.of()));
            }
        }
        return providers;
    }

    private boolean isSomethingElse(String name, Class<?> userClass, Class<? extends Annotation> annotation) {
        MergedAnnotations own = MergedAnnotations.from(userClass);
        return !own.isPresent(annotation) && !isOnBeanMethod(name, annotation)
                && ANNOTATIONS.stream().anyMatch(other -> own.isPresent(other) && isFound(name, other));
    }

    /** Not e.g. the business that a factory bean creates, if it only declares the type of the default implementation. */
    private boolean isFound(String name, Class<? extends Annotation> annotation) {
        return withTarget(name).anyMatch(one -> beanFactory.findAnnotationOnBean(one, annotation) != null);
    }

    /** What a {@code @Bean} method says about its bean counts, whatever the class is. */
    private boolean isOnBeanMethod(String name, Class<? extends Annotation> annotation) {
        return beanFactory instanceof ConfigurableBeanFactory factory && withTarget(name).anyMatch(one -> beanFactory.containsBeanDefinition(one)
                && factory.getMergedBeanDefinition(one) instanceof RootBeanDefinition definition
                && definition.getResolvedFactoryMethod() instanceof Method method
                && MergedAnnotations.from(method, SearchStrategy.TYPE_HIERARCHY).isPresent(annotation));
    }

    /** The name of the bean, and the one that its target has if it is a scoped bean. */
    private Stream<String> withTarget(String name) {
        String target = ScopedProxyUtils.getTargetBeanName(name);
        return beanFactory.containsBeanDefinition(target) ? Stream.of(name, target) : Stream.of(name);
    }

    private static Set<Class<?>> inheritedFrom(Class<?> type, Class<? extends Annotation> annotation) {
        return supertypes(type).flatMap(parent -> isA(parent, annotation) ? Stream.of(parent) : inheritedFrom(parent, annotation).stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static boolean isA(Class<?> type, Class<? extends Annotation> annotation) {
        MergedAnnotations own = MergedAnnotations.from(type);
        return own.isPresent(annotation)
                || ANNOTATIONS.stream().noneMatch(own::isPresent) && supertypes(type).anyMatch(parent -> isA(parent, annotation));
    }

    private static Stream<Class<?>> supertypes(Class<?> type) {
        return Stream.concat(Stream.ofNullable(type.getSuperclass()), Stream.of(type.getInterfaces()));
    }

    /**
     * What a {@code @Bean} method that returned {@code null} becomes: an object of Spring that equals {@code null}. Beans of
     * the application are not asked, their {@code equals} may not expect it.
     */
    private static boolean isNullBean(Object bean) {
        return bean.getClass().getPackageName().startsWith("org.springframework.") && bean.equals(null);
    }
}
