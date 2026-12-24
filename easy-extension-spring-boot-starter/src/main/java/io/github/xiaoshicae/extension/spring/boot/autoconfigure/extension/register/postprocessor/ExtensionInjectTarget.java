package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ExtensionPointBeanNameGenerator;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.core.ResolvableType;

import java.util.List;

/**
 * What an {@code @ExtensionInject} field or parameter asks for, by its type: the first matched implementation of
 * {@code X}, or for a {@code List<X>} all matched ones.
 *
 * @param point the type {@code X}, not necessarily an extension point
 * @param all   whether a list is asked for
 */
record ExtensionInjectTarget(Class<?> point, boolean all) {

    /**
     * @return {@code null} for a {@code List} without a resolvable element type
     */
    static ExtensionInjectTarget of(ResolvableType type) {
        if (type.resolve() != List.class) {
            return new ExtensionInjectTarget(type.toClass(), false);
        }
        Class<?> element = type.getGeneric(0).resolve();
        return element == null ? null : new ExtensionInjectTarget(element, true);
    }

    /**
     * @return the proxy to inject, or {@code null} if no such extension point was scanned
     */
    Object findProxy(BeanFactory beanFactory) {
        String beanName = all ? ExtensionPointBeanNameGenerator.genAllMatchedExtensionBeanName(point.getName())
                : ExtensionPointBeanNameGenerator.genFirstMatchedExtensionBeanName(point.getName());
        return beanFactory.containsBean(beanName) ? beanFactory.getBean(beanName) : null;
    }

    String notScannedMessage() {
        return String.format(
                "@ExtensionInject cannot inject [%s]: it is not a scanned extension point. Ensure the @ExtensionPoint interface is in "
                        + "a scanned package (the application package, or add it with @ExtensionScan).", point.getName());
    }
}
