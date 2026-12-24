package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * The one request parameter type all abilities and businesses match on.
 */
final class MatcherParamType {

    private MatcherParamType() {
    }

    /**
     * The request parameter type: the configured one (every matcher must accept it), else the most specific type
     * the matchers declare (every other matcher must accept it), {@code null} if none declares one.
     */
    static <T> Class<?> determine(Map<String, Registry.AbilityEntry<T>> abilities,
                                  Map<String, Registry.BusinessEntry<T>> businesses,
                                  Class<?> explicitType) {
        Map<String, Class<?>> declared = new LinkedHashMap<>();
        for (Registry.AbilityEntry<T> ability : abilities.values()) {
            addIfKnown(declared, "ability [" + ability.code() + "]", ability.matcher(), ability.provider());
        }
        for (Registry.BusinessEntry<T> business : businesses.values()) {
            addIfKnown(declared, "business [" + business.code() + "]", business.matcher(), business.provider());
        }

        if (explicitType == null) {
            return mostSpecific(declared);
        }
        declared.forEach((owner, type) -> {
            if (!type.isAssignableFrom(explicitType)) {
                throw new RegistrationException(String.format("%s matches on [%s], which does not accept the configured matcher param type [%s]",
                        owner, type.getName(), explicitType.getName()));
            }
        });
        return explicitType;
    }

    private static Class<?> mostSpecific(Map<String, Class<?>> declared) {
        Class<?> mostSpecific = null;
        for (Class<?> type : declared.values()) {
            if (mostSpecific == null || mostSpecific.isAssignableFrom(type)) {
                mostSpecific = type;
            }
        }
        for (Class<?> type : declared.values()) {
            if (!type.isAssignableFrom(mostSpecific)) {
                throw new RegistrationException("abilities and businesses match on different parameter types: "
                        + new ArrayList<>(new LinkedHashSet<>(declared.values())) + ", they must share one (or set matcherParamType explicitly)");
            }
        }
        return mostSpecific;
    }

    private static void addIfKnown(Map<String, Class<?>> declared, String owner, Matcher<?> matcher, Provider provider) {
        // the implementation may be a proxy, whose user class carries the generics; a separate matcher speaks for itself
        Class<?> type = MatcherTypes.matcherParamTypeOf(matcher == provider.impl() ? provider.userClass() : matcher.getClass());
        if (type != null) {
            declared.put(owner, type);
        }
    }
}
