package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ExtensionPointBeanNameGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes {@code @ExtensionInject} work on every injection point Spring autowires (constructor and method
 * parameters, or fields that are also {@code @Autowired}), not only on the fields handled by
 * {@link ExtensionInjectAnnotationBeanPostProcessor}.
 * <p>
 * Without this, a {@code List<X>} parameter would be autowired by Spring as <em>every</em> bean implementing
 * {@code X}, instead of the session-aware all-matched proxy. Only {@code X} and {@code List<X>} of a registered
 * extension point are answered here, with the same proxy beans the field injection uses. An extension point that was not
 * scanned is an error, as it is for fields: Spring would inject an implementation, or all of them, whatever the business
 * is. A parameter of any other type (a {@code Set<X>}, a type that is no extension point, ...) is left to Spring's regular
 * autowiring, with a warning.
 * </p>
 * <p>
 * It also makes an extension point with type parameters behave like any other when it is autowired without the annotation:
 * see {@link #checkGenericTypeMatch}.
 * </p>
 */
class ExtensionInjectAutowireCandidateResolver extends ContextAnnotationAutowireCandidateResolver {
    private static final Logger logger = LoggerFactory.getLogger(ExtensionInjectAutowireCandidateResolver.class);

    /** A parameter is resolved for every new instance of the bean, e.g. of a prototype: warn once. */
    private final Set<MethodParameter> ignored = ConcurrentHashMap.newKeySet();

    @Override
    public Object getLazyResolutionProxyIfNecessary(DependencyDescriptor descriptor, String beanName) {
        if (descriptor.getAnnotation(ExtensionInject.class) != null) {
            ExtensionInjectTarget target = ExtensionInjectTarget.of(descriptor.getResolvableType());
            Object proxy = target == null ? null : target.findProxy(getBeanFactory());
            if (proxy != null) {
                return proxy;
            }
            if (target != null && target.isExtensionPoint()) {
                throw new BeanCreationException(target.notScannedMessage());
            }
            warnIgnored(descriptor, beanName);
        }
        return super.getLazyResolutionProxyIfNecessary(descriptor, beanName);
    }

    /**
     * For {@code Price<Order>} Spring prefers a bean that declares exactly that to the proxy, which does not know the type
     * argument: if only one business implements {@code Price<Order>}, that business would answer for all others. The proxy
     * matches whatever the type argument is, and being primary it is then the one that is injected. Another implementation
     * still gets what Spring prefers: it builds on that bean, and the proxy could lead back to itself.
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

    private void warnIgnored(DependencyDescriptor descriptor, String beanName) {
        MethodParameter parameter = descriptor.getMethodParameter(); // null for a field, which is an error of its own
        if (parameter != null && ignored.add(parameter)) {
            logger.warn("[Easy Extension] bean [{}], parameter {} of {}: the annotation is ignored and Spring injects the beans of the "
                            + "type, whatever the business is; this will fail the startup in 6.0. {}", beanName, parameter.getParameterIndex(),
                    parameter.getExecutable(), ExtensionInjectTarget.unsupportedMessage(descriptor.getResolvableType()));
        }
    }
}
