package io.github.xiaoshicae.extension.core;

import io.github.xiaoshicae.extension.core.definition.AbilityDefinition;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.core.internal.AnnotationReader;
import io.github.xiaoshicae.extension.core.internal.Assembler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Collects everything to register, then validates it all at once in {@link #build()}. Not thread-safe.
 * <p>
 * Annotated objects ({@code ability(Object)} etc.) are read from the annotations of their class; pass the user's
 * class explicitly when the object is a proxy of it (the extension points are derived from that class).
 * </p>
 *
 * @param <T> matcher param type
 */
public final class ExtensionContextBuilder<T> {
    private final Set<Class<?>> extensionPoints = new LinkedHashSet<>();
    private final List<DefaultImplementationDefinition> defaultImplementations = new ArrayList<>();
    private final List<AbilityDefinition<T>> abilities = new ArrayList<>();
    private final List<BusinessDefinition<T>> businesses = new ArrayList<>();
    private boolean strict = true;
    private Class<?> matcherParamType;

    ExtensionContextBuilder() {
    }

    /**
     * Registers extension points: public interfaces annotated with {@code @ExtensionPoint}.
     */
    public ExtensionContextBuilder<T> extensionPoint(Class<?>... types) {
        extensionPoints.addAll(Arrays.asList(requireNonNull(types, "extension points")));
        return this;
    }

    /** Registers an object whose class is annotated with {@code @DefaultImplementation}. */
    public ExtensionContextBuilder<T> defaultImplementation(Object implementation) {
        return defaultImplementation(implementation, requireNonNull(implementation, "implementation").getClass());
    }

    /** Registers an object together with the annotated class behind it, e.g. the target class of a proxy. */
    public ExtensionContextBuilder<T> defaultImplementation(Object implementation, Class<?> userClass) {
        return defaultImplementation(AnnotationReader.defaultImplementation(requireNonNull(implementation, "implementation"), requireNonNull(userClass, "user class")));
    }

    /**
     * Registers an implementation as the default of this one extension point only, without an annotated class,
     * e.g. a lambda for a single-method extension point. Other extension points the object happens to implement
     * are not affected.
     */
    public <E> ExtensionContextBuilder<T> defaultImplementationFor(Class<E> point, E implementation) {
        requireNonNull(point, "point");
        return defaultImplementation(DefaultImplementationDefinition.of(requireNonNull(implementation, "implementation")).forPoints(point));
    }

    /** Registers a default implementation described without annotations. */
    public ExtensionContextBuilder<T> defaultImplementation(DefaultImplementationDefinition definition) {
        defaultImplementations.add(requireNonNull(definition, "definition"));
        return this;
    }

    /**
     * Registers an object whose class is annotated with {@code @Ability} and implements {@code Matcher}, or an
     * {@link AbilityDefinition} whose matcher is declared for another type, e.g. {@code Object}.
     */
    @SuppressWarnings("unchecked") // as unchecked as the matcher of an annotated object
    public ExtensionContextBuilder<T> ability(Object implementation) {
        if (implementation instanceof AbilityDefinition<?> definition) {
            return ability((AbilityDefinition<T>) definition);
        }
        return ability(implementation, requireNonNull(implementation, "implementation").getClass());
    }

    /** Registers an object together with the annotated class behind it, e.g. the target class of a proxy. */
    public ExtensionContextBuilder<T> ability(Object implementation, Class<?> userClass) {
        return ability(AnnotationReader.<T>ability(requireNonNull(implementation, "implementation"), requireNonNull(userClass, "user class")));
    }

    /** Registers an ability described without annotations. */
    public ExtensionContextBuilder<T> ability(AbilityDefinition<T> definition) {
        abilities.add(requireNonNull(definition, "definition"));
        return this;
    }

    /**
     * Registers an object whose class is annotated with {@code @Business} and implements {@code Matcher}, or a
     * {@link BusinessDefinition} whose matcher is declared for another type, e.g. {@code Object}.
     */
    @SuppressWarnings("unchecked") // as unchecked as the matcher of an annotated object
    public ExtensionContextBuilder<T> business(Object implementation) {
        if (implementation instanceof BusinessDefinition<?> definition) {
            return business((BusinessDefinition<T>) definition);
        }
        return business(implementation, requireNonNull(implementation, "implementation").getClass());
    }

    /** Registers an object together with the annotated class behind it, e.g. the target class of a proxy. */
    public ExtensionContextBuilder<T> business(Object implementation, Class<?> userClass) {
        return business(AnnotationReader.<T>business(requireNonNull(implementation, "implementation"), requireNonNull(userClass, "user class")));
    }

    /** Registers a business described without annotations. */
    public ExtensionContextBuilder<T> business(BusinessDefinition<T> definition) {
        businesses.add(requireNonNull(definition, "definition"));
        return this;
    }

    /**
     * Strict (the default): exactly one business must match every request. Not strict: a request no business
     * matches is answered by the default implementations only. In both modes, several matching businesses is an
     * error ({@code MULTIPLE_BUSINESSES_MATCHED}): every business identifies its own requests with {@code match}.
     */
    public ExtensionContextBuilder<T> strict(boolean strict) {
        this.strict = strict;
        return this;
    }

    /**
     * The request parameter type; derived from the {@code Matcher<T>} implementations when not given.
     */
    public ExtensionContextBuilder<T> matcherParamType(Class<?> matcherParamType) {
        this.matcherParamType = matcherParamType;
        return this;
    }

    private static <V> V requireNonNull(V value, String name) {
        if (value == null) {
            throw new RegistrationException(name + " should not be null");
        }
        return value;
    }

    /**
     * Validates everything and builds the immutable context.
     *
     * @throws io.github.xiaoshicae.extension.core.exception.RegistrationException if the setup is invalid
     */
    public ExtensionContext<T> build() {
        return Assembler.assemble(extensionPoints, defaultImplementations, abilities, businesses, strict, matcherParamType);
    }
}
