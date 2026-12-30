package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.core.MethodParameter;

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

    private void warnIgnored(DependencyDescriptor descriptor, String beanName) {
        MethodParameter parameter = descriptor.getMethodParameter(); // null for a field, which is an error of its own
        if (parameter != null && ignored.add(parameter)) {
            logger.warn("[Easy Extension] bean [{}], parameter {} of {}: the annotation is ignored and Spring injects the beans of the "
                            + "type, whatever the business is; this will fail the startup in 6.0. {}", beanName, parameter.getParameterIndex(),
                    parameter.getExecutable(), ExtensionInjectTarget.unsupportedMessage(descriptor.getResolvableType()));
        }
    }
}
