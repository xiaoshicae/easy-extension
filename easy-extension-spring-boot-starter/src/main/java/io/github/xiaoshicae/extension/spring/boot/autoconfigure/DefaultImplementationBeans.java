package io.github.xiaoshicae.extension.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.ProviderBeans.Provider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Chooses the default implementations. A business or an ability that inherits {@code @DefaultImplementation} is only one
 * where nothing else is, as in earlier versions.
 */
final class DefaultImplementationBeans {
    private static final Logger logger = LoggerFactory.getLogger(DefaultImplementationBeans.class);

    private final Collection<Class<?>> points;

    /** @param points the registered extension points */
    DefaultImplementationBeans(Collection<Class<?>> points) {
        this.points = points;
    }

    /**
     * @param annotated what Spring finds by the annotation
     * @param declared  what is declared without it
     */
    List<DefaultImplementationDefinition> choose(List<Provider> annotated, Collection<DefaultImplementationDefinition> declared) {
        List<DefaultImplementationDefinition> chosen = new ArrayList<>();
        List<Provider> inheriting = new ArrayList<>();
        for (Provider provider : annotated) {
            if (provider.inheritedFrom().isEmpty()) {
                chosen.add(definitionOf(provider));
            } else {
                inheriting.add(provider);
            }
        }
        chosen.addAll(declared);

        Set<Class<?>> taken = pointsOf(chosen, this::writtenFor);
        Set<Class<?>> implemented = pointsOf(chosen, this::implementedBy);
        List<Provider> needed = new ArrayList<>();
        for (Provider provider : inheriting) {
            if (Collections.disjoint(writtenFor(definitionOf(provider)), taken)) {
                needed.add(provider);
            } else {
                requireOtherDefaults(provider, implemented);
            }
        }
        needed.forEach(provider -> chosen.add(definitionOf(provider)));
        needed.forEach(provider -> warnAnswersForAll(provider, pointsOf(chosen, this::writtenFor)));
        return chosen;
    }

    /** Otherwise a no-op could take the place of what it inherits, and nobody would notice. */
    private void requireOtherDefaults(Provider provider, Set<Class<?>> implemented) {
        for (Class<?> parent : provider.inheritedFrom()) {
            for (Class<?> point : points) {
                if (point.isAssignableFrom(parent) && !implemented.contains(point)) {
                    throw new RegistrationException(String.format("extension point [%s] has no default implementation: add a "
                                    + "@DefaultImplementation class for it ([%s] inherits the annotation from [%s], but is a business or an ability)",
                            point.getName(), provider.userClass().getName(), parent.getName()));
                }
            }
        }
    }

    private void warnAnswersForAll(Provider provider, Set<Class<?>> taken) {
        DefaultImplementationDefinition definition = definitionOf(provider);
        Collection<Class<?>> own = writtenFor(definition);
        logger.warn("[Easy Extension] [{}] is not only a business or an ability, but also the default implementation of {} for all "
                        + "others, because it inherits @DefaultImplementation from {}. Add a default implementation that is "
                        + "neither, or put the annotation on the class itself if this is intended", provider.userClass().getName(),
                implementedBy(definition).stream().filter(point -> own.contains(point) || !taken.contains(point)).map(Class::getName).toList(),
                provider.inheritedFrom().stream().map(Class::getName).toList());
    }

    /** Only a class with the annotation says itself what it is the default of: for any other bean, what its proxy adds counts as well. */
    private DefaultImplementationDefinition definitionOf(Provider provider) {
        DefaultImplementationDefinition ofBean = DefaultImplementationDefinition.of(provider.bean());
        DefaultImplementationDefinition ofClass = DefaultImplementationDefinition.of(provider.bean()).implementationClass(provider.userClass());
        return provider.userClass().isAnnotationPresent(DefaultImplementation.class) || implementedBy(ofClass).equals(implementedBy(ofBean))
                ? ofClass : ofBean;
    }

    private static Set<Class<?>> pointsOf(List<DefaultImplementationDefinition> definitions,
                                          Function<DefaultImplementationDefinition, Collection<Class<?>>> points) {
        return definitions.stream().flatMap(definition -> points.apply(definition).stream()).collect(Collectors.toSet());
    }

    private Collection<Class<?>> implementedBy(DefaultImplementationDefinition definition) {
        return !definition.points().isEmpty() ? definition.points()
                : points.stream().filter(point -> point.isAssignableFrom(definition.implementationClass())).toList();
    }

    /** Without the extension points that are only there because another one of them extends them: these may have another default. */
    private Collection<Class<?>> writtenFor(DefaultImplementationDefinition definition) {
        Collection<Class<?>> implemented = implementedBy(definition);
        return !definition.points().isEmpty() ? implemented : implemented.stream()
                .filter(point -> implemented.stream().noneMatch(other -> other != point && point.isAssignableFrom(other))).toList();
    }
}
