package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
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

    /** Whether the type is an extension point at all, scanned or not: {@code false} for a {@code Set<X>}, whose point is {@code Set}. */
    boolean isExtensionPoint() {
        return point.isAnnotationPresent(ExtensionPoint.class);
    }

    /** For a type {@code @ExtensionInject} is not defined for, e.g. {@code Set<X>}. */
    static String unsupportedMessage(ResolvableType type) {
        return String.format(
                "@ExtensionInject cannot inject [%s]: it takes an extension point X or a List<X>. For the implementations that answer the "
                        + "current request use List<X>; for all beans of the type remove @ExtensionInject. (An extension point is an "
                        + "@ExtensionPoint interface in a scanned package: the application package, or one added with @ExtensionScan.)", type);
    }

    String notScannedMessage() {
        return String.format(
                "@ExtensionInject cannot inject [%s]: it is not a scanned extension point. Ensure the @ExtensionPoint interface is in "
                        + "a scanned package (the application package, or add it with @ExtensionScan).", point.getName());
    }
}
