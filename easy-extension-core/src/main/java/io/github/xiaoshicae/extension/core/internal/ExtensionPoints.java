package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.catalog.ExtensionPointInfo;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The registered extension points, and which of them an implementation provides.
 */
final class ExtensionPoints {
    private static final Logger logger = LoggerFactory.getLogger(ExtensionPoints.class);

    private final Map<Class<?>, ExtensionPointInfo> infos;

    private ExtensionPoints(Map<Class<?>, ExtensionPointInfo> infos) {
        this.infos = Collections.unmodifiableMap(infos);
    }

    static ExtensionPoints of(Set<Class<?>> types) {
        Map<Class<?>, ExtensionPointInfo> infos = new LinkedHashMap<>();
        for (Class<?> type : types) {
            if (type == null || !type.isInterface() || !Modifier.isPublic(type.getModifiers())) {
                throw new RegistrationException(String.format("extension point [%s] should be a public interface",
                        type == null ? null : type.getName()));
            }
            ExtensionPoint annotation = type.getAnnotation(ExtensionPoint.class);
            if (annotation == null) {
                throw new RegistrationException(String.format("extension point [%s] should be annotated with @ExtensionPoint", type.getName()));
            }
            infos.put(type, new ExtensionPointInfo(type, annotation.version(), List.of(annotation.scenarios())));
            warnTypesHiddenFromProxies(type);
        }
        return new ExtensionPoints(infos);
    }

    /**
     * A proxy lives in a package of its own and cannot pass on a type that is not public: the call ends in an
     * {@link IllegalAccessError}, for an exception only once it is thrown. A warning and no error, because calls on
     * {@code context.first(...)} do not go through a proxy.
     */
    private static void warnTypesHiddenFromProxies(Class<?> point) {
        for (Method method : methodsOf(point)) {
            if (Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            List<String> hidden = Stream.concat(Stream.of(method.getReturnType()), checkedExceptionsOf(method))
                    .filter(type -> !Modifier.isPublic(type.getModifiers()) && !Modifier.isProtected(type.getModifiers()))
                    .map(Class::getTypeName).toList();
            if (!hidden.isEmpty()) {
                logger.warn("[Easy Extension] {}() of extension point [{}] returns or throws {}, which is not public: a call through an "
                        + "injected extension point then fails with an IllegalAccessError, for an exception once it is thrown. "
                        + "Make the type public", method.getName(), point.getName(), hidden);
            }
        }
    }

    /** None if a class that one of them needs is missing, e.g. of an optional dependency: without a proxy that is no problem. */
    private static Method[] methodsOf(Class<?> point) {
        try {
            return point.getMethods();
        } catch (LinkageError e) {
            logger.debug("[Easy Extension] the methods of extension point [{}] are not checked: {}", point.getName(), e.toString());
            return new Method[0];
        }
    }

    /** What a proxy has to tell apart: unchecked exceptions pass anyway, and so does a subclass of another declared exception. */
    private static Stream<Class<?>> checkedExceptionsOf(Method method) {
        List<Class<?>> declared = List.of(method.getExceptionTypes());
        return declared.stream().filter(type -> Stream.concat(Stream.of(RuntimeException.class, Error.class), declared.stream())
                .noneMatch(other -> other != type && other.isAssignableFrom(type)));
    }

    Set<Class<?>> types() {
        return infos.keySet();
    }

    Collection<ExtensionPointInfo> infos() {
        return infos.values();
    }

    /**
     * The extension points in the class hierarchy of {@code userClass}, possibly none; all must be registered.
     *
     * @param label names the implementation in error messages
     */
    Set<Class<?>> implementedBy(Class<?> userClass, Object implementation, String label) {
        Set<Class<?>> implemented = Introspector.extensionPointsOf(userClass);
        for (Class<?> point : implemented) {
            if (!infos.containsKey(point)) {
                throw new RegistrationException(String.format(
                        "extension point [%s] implemented by %s is not registered: register it, or add its package to the scan",
                        point.getName(), label));
            }
            requireInstance(point, implementation, label);
        }
        return Collections.unmodifiableSet(implemented);
    }

    /** Like {@link #implementedBy}, for an implementation that is pointless without any extension point. */
    Set<Class<?>> requireImplementedBy(Class<?> userClass, Object implementation, String label) {
        Set<Class<?>> implemented = implementedBy(userClass, implementation, label);
        if (implemented.isEmpty()) {
            throw new RegistrationException(label + " does not implement any extension point");
        }
        return implemented;
    }

    /** The given extension points, all of which must be registered and implemented. */
    Set<Class<?>> requireImplemented(Set<Class<?>> requested, Object implementation, String label) {
        for (Class<?> point : requested) {
            if (!infos.containsKey(point)) {
                throw new RegistrationException(String.format("extension point [%s] of %s is not registered", point.getName(), label));
            }
            requireInstance(point, implementation, label);
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(requested));
    }

    // the object, not its user class: a JDK dynamic proxy is not an instance of its target class
    private static void requireInstance(Class<?> point, Object implementation, String label) {
        if (!point.isInstance(implementation)) {
            throw new RegistrationException(String.format("%s is not an instance of extension point [%s]", label, point.getName()));
        }
    }
}
