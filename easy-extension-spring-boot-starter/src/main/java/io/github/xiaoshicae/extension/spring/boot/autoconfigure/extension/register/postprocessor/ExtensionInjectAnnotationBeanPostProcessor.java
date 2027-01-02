package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.springframework.beans.BeansException;
import org.springframework.beans.PropertyValues;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.config.InstantiationAwareBeanPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.PriorityOrdered;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Injects the session-aware extension point proxies into {@link ExtensionInject}-annotated fields
 * (including private and inherited ones). Constructor and method parameters are handled by
 * {@link ExtensionInjectAutowireCandidateResolver}.
 */
public class ExtensionInjectAnnotationBeanPostProcessor implements InstantiationAwareBeanPostProcessor, PriorityOrdered, BeanFactoryAware,
        SmartInitializingSingleton {
    private final Map<Class<?>, List<Field>> injectableFieldsCache = new ConcurrentHashMap<>(256);
    private final Refusals refusals = new Refusals();

    private BeanFactory beanFactory;

    @Override
    public void setBeanFactory(BeanFactory beanFactory) throws BeansException {
        this.beanFactory = beanFactory;
    }

    /**
     * As early as {@code @Autowired}. Advisors and other post-processors are created while the post-processors are being
     * registered: with any later one, a field of a bean they depend on would silently stay {@code null}.
     */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 2;
    }

    @Override
    public PropertyValues postProcessProperties(PropertyValues pvs, Object bean, String beanName) {
        List<Field> fields = injectableFieldsCache.computeIfAbsent(bean.getClass(), this::findInjectableFields);
        for (Field field : fields) {
            inject(bean, beanName, field);
        }
        return pvs;
    }

    /**
     * Annotated fields of the class and its superclasses, superclass fields first.
     */
    private List<Field> findInjectableFields(Class<?> clazz) {
        if (!AnnotationUtils.isCandidateClass(clazz, ExtensionInject.class)) {
            return List.of();
        }
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = clazz; current != null && current != Object.class; current = current.getSuperclass()) {
            List<Field> declared = new ArrayList<>();
            for (Field field : current.getDeclaredFields()) {
                if (!field.isAnnotationPresent(ExtensionInject.class)) {
                    continue;
                }
                if (Modifier.isStatic(field.getModifiers())) {
                    throw new BeanCreationException("@ExtensionInject annotation is not supported on static fields: " + field);
                }
                declared.add(field);
            }
            fields.addAll(0, declared);
        }
        return List.copyOf(fields);
    }

    private void inject(Object bean, String beanName, Field field) {
        // the bean's class tells what a type variable of a generic superclass stands for
        Object dependency = findProxy(beanName, field, ResolvableType.forField(field, bean.getClass()));
        try {
            ReflectionUtils.makeAccessible(field);
        } catch (RuntimeException e) {
            // e.g. InaccessibleObjectException (JPMS) or SecurityException under a SecurityManager
            throw new BeanCreationException(String.format(
                    "%s of class [%s] cannot make field [%s] accessible for @ExtensionInject. " +
                    "If running under a SecurityManager or JPMS, grant reflective access to the declaring class.",
                    beanName, bean.getClass(), field.getName()), e);
        }
        try {
            // the constructor may have set it already: JDK 26 and later warn about writing a final field, and will refuse it
            if (field.get(bean) != dependency) {
                field.set(bean, dependency);
            }
        } catch (IllegalAccessException e) {
            throw new BeanCreationException(String.format(
                    "%s of class [%s] inject dependency of field [%s] failed",
                    beanName, bean.getClass(), field.getName()), e);
        }
    }

    private Object findProxy(String beanName, Field field, ResolvableType type) {
        ExtensionInjectTarget target = ExtensionInjectTarget.of(type);
        if (target == null) {
            throw new BeanCreationException(String.format(
                    "@ExtensionInject on field [%s] of class [%s] requires a generic type parameter, e.g., List<MyExtension>",
                    field.getName(), field.getDeclaringClass().getName()));
        }
        Object proxy = target.findProxy(beanFactory);
        if (proxy == null) {
            throw new BeanCreationException(beanName, String.format("field [%s] of class [%s]: %s",
                    field.getName(), field.getDeclaringClass().getName(),
                    target.isExtensionPoint() ? target.notScannedMessage() : ExtensionInjectTarget.unsupportedMessage(type)));
        }
        List<String> hidden = target.hiddenTypes();
        if (!hidden.isEmpty()) {
            throw refusals.add(new DependencyDescriptor(field, true), target.hiddenTypesMessage(hidden));
        }
        return proxy;
    }

    @Override
    public void afterSingletonsInstantiated() {
        refusals.failIfAny();
    }
}
