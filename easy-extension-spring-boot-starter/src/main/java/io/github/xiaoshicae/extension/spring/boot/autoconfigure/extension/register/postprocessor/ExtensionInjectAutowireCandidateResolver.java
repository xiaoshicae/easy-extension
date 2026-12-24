package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;

/**
 * Makes {@code @ExtensionInject} work on every injection point Spring autowires (constructor and method
 * parameters, or fields that are also {@code @Autowired}), not only on the fields handled by
 * {@link ExtensionInjectAnnotationBeanPostProcessor}.
 * <p>
 * Without this, a {@code List<X>} parameter would be autowired by Spring as <em>every</em> bean implementing
 * {@code X}, instead of the session-aware all-matched proxy. Only {@code X} and {@code List<X>} of a registered
 * extension point are answered here, with the same proxy beans the field injection uses. An extension point that was not
 * scanned is an error, as it is for fields: Spring would inject an implementation, or all of them, whatever the business
 * is. Any other injection point (a {@code Set<X>}, a type that is no extension point, ...) is left to Spring's regular
 * autowiring.
 * </p>
 */
class ExtensionInjectAutowireCandidateResolver extends ContextAnnotationAutowireCandidateResolver {

    @Override
    public Object getLazyResolutionProxyIfNecessary(DependencyDescriptor descriptor, String beanName) {
        if (descriptor.getAnnotation(ExtensionInject.class) != null) {
            ExtensionInjectTarget target = ExtensionInjectTarget.of(descriptor.getResolvableType());
            Object proxy = target == null ? null : target.findProxy(getBeanFactory());
            if (proxy != null) {
                return proxy;
            }
            if (target != null && target.point().isAnnotationPresent(ExtensionPoint.class)) {
                throw new BeanCreationException(target.notScannedMessage());
            }
        }
        return super.getLazyResolutionProxyIfNecessary(descriptor, beanName);
    }
}
