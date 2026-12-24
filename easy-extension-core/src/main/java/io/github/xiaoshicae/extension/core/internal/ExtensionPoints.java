package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.catalog.ExtensionPointInfo;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;

import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The registered extension points, and which of them an implementation provides.
 */
final class ExtensionPoints {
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
        }
        return new ExtensionPoints(infos);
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
