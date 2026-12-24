package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ExtensionPointBeanNameGenerator;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.core.ResolvableType;

import java.util.List;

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
            String injectBeanName = ExtensionPointBeanNameGenerator.genInjectBeanName(descriptor.getResolvableType());
            if (injectBeanName != null && getBeanFactory().containsBean(injectBeanName)) {
                return getBeanFactory().getBean(injectBeanName);
            }
            rejectUnscannedExtensionPoint(descriptor);
        }
        return super.getLazyResolutionProxyIfNecessary(descriptor, beanName);
    }

    private static void rejectUnscannedExtensionPoint(DependencyDescriptor descriptor) {
        ResolvableType type = descriptor.getResolvableType();
        Class<?> point = type.resolve() == List.class ? type.getGeneric(0).resolve() : type.resolve();
        if (point != null && point.isAnnotationPresent(ExtensionPoint.class)) {
            throw new BeanCreationException(String.format(
                    "@ExtensionInject cannot inject extension point [%s]: it was not scanned. Ensure the interface is in a scanned "
                            + "package (the application package, or add it with @ExtensionScan).", point.getName()));
        }
    }
}
