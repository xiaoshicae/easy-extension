package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ExtensionPointBeanNameGenerator;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.AutowireCandidateResolver;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Makes {@code @ExtensionInject} work on every injection point Spring autowires (constructor and method
 * parameters, or fields that are also {@code @Autowired}), not only on the fields handled by
 * {@link ExtensionInjectAnnotationBeanPostProcessor}.
 * <p>
 * Without this, a {@code List<X>} parameter would be autowired by Spring as <em>every</em> bean implementing
 * {@code X}, instead of the session-aware all-matched proxy. Only {@code X} and {@code List<X>} of a registered
 * extension point are answered here, with the same proxy beans the field injection uses. Anything else is an error, as it is
 * for fields: Spring would inject an implementation, or all of them, whatever the business is.
 * </p>
 * <p>
 * For the same reason an extension point that is injected without the annotation is an error, see {@link #checkAnnotated}.
 * </p>
 */
class ExtensionInjectAutowireCandidateResolver extends ContextAnnotationAutowireCandidateResolver {
    private final AutowireCandidateResolver replaced;
    private final Refusals refusals = new Refusals();

    /**
     * @param replaced the resolver that this one takes the place of; it still decides what is injected lazily
     */
    ExtensionInjectAutowireCandidateResolver(AutowireCandidateResolver replaced) {
        this.replaced = replaced;
    }

    @Override
    protected boolean isLazy(DependencyDescriptor descriptor) {
        return replaced.getLazyResolutionProxyClass(descriptor, null) != null;
    }

    @Override
    public Object getLazyResolutionProxyIfNecessary(DependencyDescriptor descriptor, String beanName) {
        if (descriptor.getAnnotation(ExtensionInject.class) == null) {
            checkAnnotated(descriptor);
            return super.getLazyResolutionProxyIfNecessary(descriptor, beanName);
        }
        ExtensionInjectTarget target = ExtensionInjectTarget.of(descriptor.getResolvableType());
        Object proxy = target == null ? null : target.findProxy(getBeanFactory());
        if (proxy == null) {
            throw target != null && target.isExtensionPoint() ? new BeanCreationException(target.notScannedMessage())
                    : refusals.add(descriptor, ExtensionInjectTarget.unsupportedMessage(descriptor.getResolvableType()));
        }
        List<String> hidden = target.hiddenTypes();
        if (!hidden.isEmpty()) {
            throw refusals.add(descriptor, target.hiddenTypesMessage(hidden));
        }
        return proxy;
    }

    /**
     * The first thing Spring asks when it looks for a bean. For what is in an {@code Optional} or an {@code ObjectProvider} it does
     * not ask {@link #getLazyResolutionProxyIfNecessary} before: it would find the proxy of an {@code X}, because that is primary,
     * but for a {@code List<X>} it would collect the beans of all businesses. So what is an error elsewhere is one here as well, for
     * an {@code ObjectProvider} only when it is used, because Spring does not look for anything before.
     * <p>An extension point that is not scanned is no error, as an application may do without what is optional.</p>
     */
    @Override
    public Object getSuggestedValue(DependencyDescriptor descriptor) {
        if (descriptor.getAnnotation(ExtensionInject.class) != null) {
            ExtensionInjectTarget target = ExtensionInjectTarget.of(descriptor.getResolvableType());
            if (target == null || !target.isExtensionPoint() || target.all() && target.isScanned(getBeanFactory())) {
                throw refusals.add(descriptor, ExtensionInjectTarget.unsupportedMessage(declaredType(descriptor)));
            }
        }
        return super.getSuggestedValue(descriptor);
    }

    /**
     * There is one way to inject an extension point, whether it is one or a list. Without the annotation one would usually be the
     * proxy as well, because that is primary, but a list would have the beans of all businesses, and nothing would tell the
     * difference. A {@code Map<String, X>} or an {@code ObjectProvider<X>} is something else: it asks the container for its beans.
     */
    private void checkAnnotated(DependencyDescriptor descriptor) {
        ExtensionInjectTarget target = ExtensionInjectTarget.ofPlain(descriptor);
        if (target.isExtensionPoint() && target.isScanned(getBeanFactory()) && !namesTheBean(descriptor, target.all())
                && !fillsAnnotatedField(descriptor.getMethodParameter(), target)) {
            throw refusals.add(descriptor, target.notAnnotatedMessage());
        }
    }

    void failIfRefused() {
        refusals.failIfAny();
    }

    /** Whether the application says which bean it wants: with a qualifier, with an expression, or with the name of a list that is a bean. */
    private boolean namesTheBean(DependencyDescriptor descriptor, boolean list) {
        String name = descriptor.getDependencyName();
        return hasQualifier(descriptor) || hasComposedQualifier(descriptor) || getSuggestedValue(descriptor) != null || list && name != null
                && getBeanFactory().containsBean(name) && getBeanFactory().isTypeMatch(name, descriptor.getResolvableType());
    }

    /**
     * Spring also follows an annotation that is annotated with a qualifier and its value, but {@link #hasQualifier} does not tell.
     * Like there, the annotations of a {@code @Bean} method do not count: they are about the bean that it creates.
     */
    private boolean hasComposedQualifier(DependencyDescriptor descriptor) {
        MethodParameter parameter = descriptor.getMethodParameter();
        boolean setter = parameter != null && (parameter.getMethod() == null || parameter.getMethod().getReturnType() == void.class);
        return Stream.concat(Arrays.stream(descriptor.getAnnotations()), setter ? Arrays.stream(parameter.getMethodAnnotations()) : Stream.empty())
                .flatMap(annotation -> Arrays.stream(annotation.annotationType().getAnnotations()))
                .anyMatch(annotation -> isQualifier(annotation.annotationType()));
    }

    /**
     * Lombok leaves the annotation on the field, unless it is told to copy it to the constructor, and a subclass may pass the value
     * on to the constructor of its superclass. The field gets the proxy anyway.
     */
    private static boolean fillsAnnotatedField(MethodParameter parameter, ExtensionInjectTarget target) {
        return parameter != null && parameter.getConstructor() != null
                && Stream.<Class<?>>iterate(parameter.getDeclaringClass(), Objects::nonNull, Class::getSuperclass)
                .flatMap(type -> Arrays.stream(type.getDeclaredFields())).filter(field -> field.isAnnotationPresent(ExtensionInject.class))
                .anyMatch(field -> target.equals(ExtensionInjectTarget.of(ResolvableType.forField(field, parameter.getDeclaringClass()))));
    }

    /**
     * For an {@code ObjectProvider<Price<Order>>}, an {@code Optional} of it, or the {@code T} of a generic superclass Spring
     * prefers a bean that declares exactly that to the proxy, which does not know the type argument: if only one business
     * implements {@code Price<Order>}, that business would answer for all others. The proxy matches whatever the type argument
     * is, and being primary it is then the one that is injected. Another implementation still gets what Spring prefers: it
     * builds on that bean, and the proxy could lead back to itself.
     */
    @Override
    protected boolean checkGenericTypeMatch(BeanDefinitionHolder holder, DependencyDescriptor descriptor) {
        Class<?> type = descriptor.getResolvableType().toClass();
        String proxyName = ExtensionPointBeanNameGenerator.genFirstMatchedExtensionBeanName(type.getName());
        return (proxyName.equals(holder.getBeanName()) && asksForOne(descriptor) && !isForImplementation(descriptor.getMember(), type))
                || super.checkGenericTypeMatch(holder, descriptor);
    }

    /** Whether the injection point belongs to an implementation, or to a {@code @Bean} method that creates one. */
    private static boolean isForImplementation(Member member, Class<?> extensionPoint) {
        return extensionPoint.isAssignableFrom(member.getDeclaringClass())
                || member instanceof Method method && extensionPoint.isAssignableFrom(method.getReturnType());
    }

    /**
     * Whether one bean is to be injected, and not all of them as a list, map, array or the stream of an
     * {@code ObjectProvider}. Among all of them the proxy would stand for one that is there already.
     */
    private static boolean asksForOne(DependencyDescriptor descriptor) {
        ResolvableType declared = declaredType(descriptor);
        if (declared.toClass() == descriptor.getDependencyType()) {
            return true;
        }
        // an Optional or ObjectProvider, possibly of a list; its stream() is not a standard lookup
        return descriptor.usesStandardBeanLookup() && !isMultiple(declared) && !isMultiple(declared.getGeneric());
    }

    /** As written in the source; for the setter of a generic superclass as the class of the bean completes it. */
    private static ResolvableType declaredType(DependencyDescriptor descriptor) {
        if (descriptor.getField() != null) {
            return ResolvableType.forType(descriptor.getField().getGenericType());
        }
        MethodParameter parameter = descriptor.getMethodParameter();
        return ResolvableType.forType(parameter.getGenericParameterType(),
                ResolvableType.forClass(parameter.getContainingClass()).as(parameter.getDeclaringClass()));
    }

    private static boolean isMultiple(ResolvableType type) {
        return type.isArray() || Collection.class.isAssignableFrom(type.toClass()) || Map.class.isAssignableFrom(type.toClass());
    }
}
