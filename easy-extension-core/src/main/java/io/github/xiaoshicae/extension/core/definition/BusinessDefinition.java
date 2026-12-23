package io.github.xiaoshicae.extension.core.definition;

import io.github.xiaoshicae.extension.core.catalog.MountInfo;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Describes a business without annotations, for programmatic assembly. {@link #ability} and {@link #self} append to the
 * precedence order; without {@code self()} the business comes first.
 *
 * @param <T> matcher param type
 */
public final class BusinessDefinition<T> {
    private final String code;
    private final Matcher<T> matcher;
    private final Object implementation;
    private Class<?> implementationClass;
    private final List<MountInfo> mounts = new ArrayList<>();

    private BusinessDefinition(String code, Matcher<T> matcher, Object implementation) {
        this.code = code;
        this.matcher = matcher;
        this.implementation = implementation;
        this.implementationClass = implementation.getClass();
    }

    /**
     * @param matcher identifies the business's requests; required (a {@code null} matcher fails the build)
     */
    public static <T> BusinessDefinition<T> of(String code, Matcher<T> matcher, Object implementation) {
        if (code == null || code.isBlank()) {
            throw new RegistrationException("business code should not be blank");
        }
        if (implementation == null) {
            throw new RegistrationException("implementation should not be null");
        }
        return new BusinessDefinition<>(code, matcher, implementation);
    }

    /** Overrides the class the implemented extension points are read from (default: the object's class). */
    public BusinessDefinition<T> implementationClass(Class<?> implementationClass) {
        if (implementationClass == null) {
            throw new RegistrationException("implementation class should not be null");
        }
        this.implementationClass = implementationClass;
        return this;
    }

    /**
     * Mounts an ability, after everything added so far.
     */
    public BusinessDefinition<T> ability(String abilityCode) {
        mounts.add(MountInfo.ability(abilityCode));
        return this;
    }

    /**
     * Places the business's own implementation here in the precedence order.
     */
    public BusinessDefinition<T> self() {
        mounts.add(MountInfo.self());
        return this;
    }

    /** The unique code. */
    public String code() {
        return code;
    }

    /** The matcher that identifies the business's requests. */
    public Matcher<T> matcher() {
        return matcher;
    }

    /** The implementation object. */
    public Object implementation() {
        return implementation;
    }

    /** The class the implemented extension points are read from. */
    public Class<?> implementationClass() {
        return implementationClass;
    }

    /** The mounted abilities and the business itself, in resolution order. */
    public List<MountInfo> mounts() {
        return Collections.unmodifiableList(mounts);
    }
}
