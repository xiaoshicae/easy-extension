package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ExtensionPointBeanNameGenerator;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.core.ResolvableType;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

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
     * What is asked for without the annotation: Spring injects all beans of {@code X} into a {@code Set<X>}, a
     * {@code Collection<X>} and an {@code X[]} as well. Of any other type, the generic type is not even read: for an optional
     * dependency, the classes in it may be missing. So may the element of a list, if that is injected lazily and never used.
     * <p>The {@code T} of a generic superclass is an {@code Object} here. Only the subclass says what it is, and with the
     * annotation the superclass would be of no use for a subclass where it is no extension point.</p>
     */
    static ExtensionInjectTarget ofPlain(DependencyDescriptor descriptor) {
        Class<?> type = descriptor.getDependencyType();
        boolean all = type.isArray() || type == List.class || type == Set.class || type == Collection.class;
        if (!all && !type.isAnnotationPresent(ExtensionPoint.class)) {
            return new ExtensionInjectTarget(type, false);
        }
        try {
            ResolvableType written = ResolvableType.forType(descriptor.getField() != null
                    ? descriptor.getField().getGenericType() : descriptor.getMethodParameter().getGenericParameterType());
            Type point = (!all ? written : type.isArray() ? written.getComponentType() : written.getGeneric()).getType();
            if (point instanceof WildcardType wildcard) {
                point = wildcard.getUpperBounds()[0];
            }
            return new ExtensionInjectTarget(point instanceof TypeVariable<?> ? Object.class : ResolvableType.forType(point).toClass(), all);
        } catch (TypeNotPresentException e) {
            return new ExtensionInjectTarget(type, false);
        }
    }

    /**
     * @return the proxy to inject, or {@code null} if no such extension point was scanned
     */
    Object findProxy(BeanFactory beanFactory) {
        return isScanned(beanFactory) ? beanFactory.getBean(proxyName()) : null;
    }

    boolean isScanned(BeanFactory beanFactory) {
        return beanFactory.containsBean(proxyName());
    }

    private String proxyName() {
        return all ? ExtensionPointBeanNameGenerator.genAllMatchedExtensionBeanName(point.getName())
                : ExtensionPointBeanNameGenerator.genFirstMatchedExtensionBeanName(point.getName());
    }

    /** Whether the type is an extension point at all, scanned or not: {@code false} for a {@code Set<X>}, whose point is {@code Set}. */
    boolean isExtensionPoint() {
        return point.isAnnotationPresent(ExtensionPoint.class);
    }

    /**
     * What the proxy of an {@code X} cannot pass on, because its class is in a package of its own: results and checked exceptions
     * that are not public. Such a call ends in an {@link IllegalAccessError}. In a {@code List<X>} are the implementations.
     */
    List<String> hiddenTypes() {
        if (all) {
            return List.of();
        }
        // the compiler adds bridge methods for callers that only know a supertype; whoever calls X itself does not need them
        return Arrays.stream(point.getMethods()).filter(method -> !Modifier.isStatic(method.getModifiers()) && !method.isBridge())
                .flatMap(method -> Stream.concat(Stream.of(method.getReturnType()), checkedExceptionsOf(method)))
                .filter(type -> !Modifier.isPublic(type.getModifiers()) && !Modifier.isProtected(type.getModifiers()))
                .map(Class::getTypeName).distinct().sorted().toList();
    }

    /** The ones a proxy has to tell apart: unchecked exceptions pass anyway, and so does a subclass of another declared exception. */
    private static Stream<Class<?>> checkedExceptionsOf(Method method) {
        List<Class<?>> declared = List.of(method.getExceptionTypes());
        return declared.stream().filter(type -> Stream.concat(Stream.of(RuntimeException.class, Error.class), declared.stream())
                .noneMatch(other -> other != type && other.isAssignableFrom(type)));
    }

    String hiddenTypesMessage(List<String> hidden) {
        return String.format("@ExtensionInject cannot inject [%s]: its methods return or throw types that are not public: %s. "
                + "Such a call would end in an IllegalAccessError. Make these types public.", point.getName(), hidden);
    }

    /** For an extension point that is injected without the annotation. */
    String notAnnotatedMessage() {
        String name = point.getSimpleName();
        return "inject the extension point [" + point.getName() + "] with @ExtensionInject. " + (all
                ? "A List<" + name + "> then has the implementations that answer the current request. Without the annotation it would have the "
                + "beans of all businesses; if these are meant, use a Map<String, " + name + ">."
                : "If one particular bean is meant, e.g. the one that an implementation builds on, ask for its class or add a @Qualifier.");
    }

    /** For a type {@code @ExtensionInject} is not defined for, e.g. {@code Set<X>}. */
    static String unsupportedMessage(ResolvableType type) {
        return String.format(
                "@ExtensionInject cannot inject [%s]: it takes an extension point X or a List<X>. For the implementations that answer the "
                        + "current request use List<X>; for all beans use a Map<String, X> without @ExtensionInject; for a type that is no "
                        + "extension point remove @ExtensionInject. (An extension point is an @ExtensionPoint interface in a scanned "
                        + "package: the application package, or one added with @ExtensionScan.)", type);
    }

    String notScannedMessage() {
        return String.format(
                "@ExtensionInject cannot inject [%s]: it is not a scanned extension point. Ensure the @ExtensionPoint interface is in "
                        + "a scanned package (the application package, or add it with @ExtensionScan).", point.getName());
    }
}
