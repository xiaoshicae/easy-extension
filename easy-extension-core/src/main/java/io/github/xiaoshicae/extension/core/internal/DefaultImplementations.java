package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.catalog.DefaultImplementationInfo;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which default implementation backs which extension point.
 *
 * @param byPoint one entry for every registered extension point
 * @param infos   the provided ones with the extension points they back, without the no-ops of the framework
 */
record DefaultImplementations(Map<Class<?>, Provider> byPoint, List<DefaultImplementationInfo> infos) {

    /**
     * When an extension point extends another one, a default of the sub-interface implements both; a default written for
     * the parent itself takes precedence there.
     */
    static DefaultImplementations assign(List<DefaultImplementationDefinition> definitions, ExtensionPoints points) {
        List<Provider> entries = new ArrayList<>();
        Map<Class<?>, Provider> byPoint = new LinkedHashMap<>();
        for (DefaultImplementationDefinition definition : definitions) {
            String label = "default implementation [" + definition.implementationClass().getName() + "]";
            boolean restricted = !definition.points().isEmpty();
            Set<Class<?>> implemented = restricted
                    ? points.requireImplemented(definition.points(), definition.implementation(), label)
                    : points.requireImplementedBy(definition.implementationClass(), definition.implementation(), label);
            Provider entry = new Provider(definition.implementation(), definition.implementationClass(), implemented);
            entries.add(entry);
            for (Class<?> point : implemented) {
                if (restricted || !isInherited(point, implemented)) {
                    put(byPoint, point, entry);
                }
            }
        }
        byPoint.putAll(inherited(entries, byPoint.keySet()));

        List<DefaultImplementationInfo> infos = entries.stream()
                .map(entry -> new DefaultImplementationInfo(entry.userClass(),
                        entry.points().stream().filter(point -> byPoint.get(point) == entry).toList()))
                .toList();
        points.types().forEach(point -> byPoint.computeIfAbsent(point, DefaultImplementations::noOp));
        return new DefaultImplementations(Collections.unmodifiableMap(byPoint), infos);
    }

    /** Defaults of sub-interfaces, for the parents that have no default of their own. */
    private static Map<Class<?>, Provider> inherited(List<Provider> entries, Set<Class<?>> backed) {
        Map<Class<?>, Provider> inherited = new LinkedHashMap<>();
        for (Provider entry : entries) {
            for (Class<?> point : entry.points()) {
                if (!backed.contains(point)) {
                    put(inherited, point, entry);
                }
            }
        }
        return inherited;
    }

    /** Whether the point is only there because another implemented extension point extends it. */
    private static boolean isInherited(Class<?> point, Set<Class<?>> implemented) {
        return implemented.stream().anyMatch(other -> other != point && point.isAssignableFrom(other));
    }

    private static void put(Map<Class<?>, Provider> target, Class<?> point, Provider entry) {
        Provider previous = target.putIfAbsent(point, entry);
        if (previous != null) {
            String one = previous.userClass().getName();
            String other = entry.userClass().getName();
            throw new RegistrationException(String.format("extension point [%s] has more than one default implementation: ", point.getName())
                    + (one.equals(other)
                    ? String.format("[%s] is registered twice, e.g. scanned and declared as a bean", one)
                    : String.format("[%s] and [%s]", one, other)));
        }
    }

    /** For an extension point nobody provided a default for: possible only when no method needs a return value. */
    private static Provider noOp(Class<?> point) {
        if (!NoOpDefaults.canBeNoOp(point)) {
            throw new RegistrationException(String.format(
                    "extension point [%s] has no default implementation: add a @DefaultImplementation class for it "
                            + "(only an extension point whose methods all return void gets a no-op default automatically)",
                    point.getName()));
        }
        return new Provider(NoOpDefaults.create(point), point, Set.of(point));
    }
}
