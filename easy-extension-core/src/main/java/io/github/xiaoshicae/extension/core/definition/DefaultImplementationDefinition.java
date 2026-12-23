package io.github.xiaoshicae.extension.core.definition;

import io.github.xiaoshicae.extension.core.exception.RegistrationException;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Describes a default implementation without annotations, for programmatic assembly.
 */
public final class DefaultImplementationDefinition {
    private final Object implementation;
    private Class<?> implementationClass;
    private Set<Class<?>> points = Set.of();

    private DefaultImplementationDefinition(Object implementation) {
        this.implementation = implementation;
        this.implementationClass = implementation.getClass();
    }

    /** Describes {@code implementation} as a default implementation. */
    public static DefaultImplementationDefinition of(Object implementation) {
        if (implementation == null) {
            throw new RegistrationException("implementation should not be null");
        }
        return new DefaultImplementationDefinition(implementation);
    }

    /** Overrides the class the implemented extension points are read from (default: the object's class). */
    public DefaultImplementationDefinition implementationClass(Class<?> implementationClass) {
        if (implementationClass == null) {
            throw new RegistrationException("implementation class should not be null");
        }
        this.implementationClass = implementationClass;
        return this;
    }

    /**
     * Restricts the default to these extension points instead of every extension point the implementation's
     * class hierarchy provides.
     */
    public DefaultImplementationDefinition forPoints(Class<?>... points) {
        Set<Class<?>> restricted = points == null ? Set.of() : new LinkedHashSet<>(Arrays.asList(points));
        if (restricted.isEmpty() || restricted.contains(null)) {
            throw new RegistrationException("points should not be empty or contain null");
        }
        this.points = Set.copyOf(restricted);
        return this;
    }

    /**
     * The explicit extension points of this default, empty when they are derived from the implementation's class.
     */
    public Set<Class<?>> points() {
        return points;
    }

    /**
     * The default implementation object.
     */
    public Object implementation() {
        return implementation;
    }

    /**
     * The class the framework reads the implemented extension points from.
     */
    public Class<?> implementationClass() {
        return implementationClass;
    }
}
