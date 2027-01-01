package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.catalog.AbilityInfo;
import io.github.xiaoshicae.extension.core.catalog.BusinessInfo;
import io.github.xiaoshicae.extension.core.catalog.ExtensionCatalog;
import io.github.xiaoshicae.extension.core.catalog.MountInfo;
import io.github.xiaoshicae.extension.core.definition.AbilityDefinition;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates all definitions together and builds the immutable context. Every problem is a {@link RegistrationException}.
 */
public final class Assembler {
    private static final Logger logger = LoggerFactory.getLogger(Assembler.class);

    private Assembler() {
    }

    public static <T> ExtensionContext<T> assemble(Set<Class<?>> pointTypes,
                                                   List<DefaultImplementationDefinition> defaultDefinitions,
                                                   List<AbilityDefinition<T>> abilityDefinitions,
                                                   List<BusinessDefinition<T>> businessDefinitions,
                                                   boolean strict,
                                                   Class<?> explicitMatcherParamType) {
        ExtensionPoints points = ExtensionPoints.of(pointTypes);
        DefaultImplementations defaults = DefaultImplementations.assign(defaultDefinitions, points);
        Map<String, Registry.AbilityEntry<T>> abilities = abilities(abilityDefinitions, points);
        Map<String, Registry.BusinessEntry<T>> businesses = businesses(businessDefinitions, abilities, points);

        ExtensionCatalog catalog = new ExtensionCatalog(
                List.copyOf(points.infos()),
                abilities.values().stream().map(a -> new AbilityInfo(a.code(), a.provider().userClass(), List.copyOf(a.provider().points()), a.requires(), a.excludes())).toList(),
                businesses.values().stream().map(b -> new BusinessInfo(b.code(), b.provider().userClass(), List.copyOf(b.provider().points()), b.mounts())).toList(),
                defaults.infos(),
                MatcherParamType.determine(abilities, businesses, explicitMatcherParamType));
        logger.info("[Easy Extension] context built: {} extension points, {} default implementations, {} abilities, {} businesses {}",
                points.types().size(), defaults.infos().size(), abilities.size(), businesses.size(), businesses.keySet());
        return new DefaultExtensionContext<>(new Registry<>(abilities, businesses, defaults.byPoint(), strict, catalog));
    }

    private static <T> Map<String, Registry.AbilityEntry<T>> abilities(List<AbilityDefinition<T>> definitions, ExtensionPoints points) {
        Map<String, Registry.AbilityEntry<T>> abilities = new LinkedHashMap<>();
        for (AbilityDefinition<T> definition : definitions) {
            String label = "ability [" + definition.code() + "]";
            if (definition.matcher() == null) {
                throw new RegistrationException(label + " should implement Matcher");
            }
            Set<Class<?>> implemented = points.requireImplementedBy(definition.implementationClass(), definition.implementation(), label);
            Registry.AbilityEntry<T> entry = new Registry.AbilityEntry<>(definition.code(), definition.matcher(),
                    new Provider(definition.implementation(), definition.implementationClass(), implemented),
                    List.copyOf(definition.requires()), List.copyOf(definition.excludes()));
            Registry.AbilityEntry<T> other = abilities.putIfAbsent(definition.code(), entry);
            if (other != null) {
                throw alreadyRegistered(label, other.provider(), entry.provider());
            }
        }
        AbilityConstraints.checkDeclarations(abilities);
        return Collections.unmodifiableMap(abilities);
    }

    private static <T> Map<String, Registry.BusinessEntry<T>> businesses(List<BusinessDefinition<T>> definitions,
                                                                        Map<String, Registry.AbilityEntry<T>> abilities,
                                                                        ExtensionPoints points) {
        Map<String, Registry.BusinessEntry<T>> businesses = new LinkedHashMap<>();
        for (BusinessDefinition<T> definition : definitions) {
            String code = definition.code();
            String label = "business [" + code + "]";
            if (definition.matcher() == null) {
                throw new RegistrationException(label + " should implement Matcher");
            }
            if (abilities.containsKey(code)) {
                throw new RegistrationException(String.format("code [%s] is used by both an ability and a business", code));
            }
            // may be empty: a business can just identify a request and leave every extension point to its default
            Set<Class<?>> implemented = points.implementedBy(definition.implementationClass(), definition.implementation(), label);
            Set<String> mounted = mountedAbilities(definition, abilities);
            Registry.BusinessEntry<T> entry = new Registry.BusinessEntry<>(code, definition.matcher(),
                    new Provider(definition.implementation(), definition.implementationClass(), implemented), withSelf(definition.mounts()));
            Registry.BusinessEntry<T> other = businesses.putIfAbsent(code, entry);
            if (other != null) {
                throw alreadyRegistered(label, other.provider(), entry.provider());
            }
            AbilityConstraints.checkMounted(code, mounted, abilities);
            if (!placesItself(definition.mounts())) {
                warnShadowedAbilities(entry, mounted, abilities);
            }
        }
        return Collections.unmodifiableMap(businesses);
    }

    /** Codes of the abilities the business mounts, in order; checks its {@code abilities} on the way. */
    private static Set<String> mountedAbilities(BusinessDefinition<?> definition, Map<String, ?> abilities) {
        Set<String> mounted = new LinkedHashSet<>();
        boolean hasSelf = false;
        for (MountInfo mount : definition.mounts()) {
            if (mount.isSelf()) {
                if (hasSelf) {
                    throw new RegistrationException(String.format("business [%s] places itself (Self) more than once in abilities", definition.code()));
                }
                hasSelf = true;
            } else if (!abilities.containsKey(mount.abilityCode())) {
                throw new RegistrationException(String.format(
                        "business [%s] uses ability [%s] which is not registered: register it, or add its package to the scan",
                        definition.code(), mount.abilityCode()));
            } else if (!mounted.add(mount.abilityCode())) {
                throw new RegistrationException(String.format("business [%s] uses ability [%s] more than once",
                        definition.code(), mount.abilityCode()));
            }
        }
        return mounted;
    }

    private static RegistrationException alreadyRegistered(String label, Provider first, Provider second) {
        String one = first.userClass().getName();
        String other = second.userClass().getName();
        return new RegistrationException(label + " already registered: " + (one.equals(other)
                ? String.format("[%s] uses this code twice, e.g. scanned and declared as a bean", one)
                : String.format("both [%s] and [%s] use this code", one, other)));
    }

    private static boolean placesItself(List<MountInfo> mounts) {
        return mounts.stream().anyMatch(MountInfo::isSelf);
    }

    /** A business that does not list {@code Self} comes first. */
    private static List<MountInfo> withSelf(List<MountInfo> mounts) {
        List<MountInfo> result = new ArrayList<>(mounts);
        if (!placesItself(mounts)) {
            result.add(0, MountInfo.self());
        }
        return List.copyOf(result);
    }

    /**
     * A business that does not list {@code Self} comes first, so a mounted ability never answers for an extension point
     * the business implements too. Easily overlooked, hence the warning; listing {@code Self} states the order and ends it.
     */
    private static <T> void warnShadowedAbilities(Registry.BusinessEntry<T> business, Set<String> mounted,
                                                  Map<String, Registry.AbilityEntry<T>> abilities) {
        for (String abilityCode : mounted) {
            List<String> shared = abilities.get(abilityCode).provider().points().stream()
                    .filter(business.provider()::provides).map(Class::getName).toList();
            if (!shared.isEmpty()) {
                logger.warn("[Easy Extension] business [{}] implements {} itself and comes before ability [{}], which is therefore "
                                + "never the first choice there. To let the ability win, list Self after it: abilities = "
                                + "{TheAbility.class, Self.class}; if the order is intended, list Self first to end this warning",
                        business.code(), shared, abilityCode);
            }
        }
    }
}
