package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.exception.RegistrationException;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks {@code requires} and {@code excludes}: that they make sense by themselves, and that every business keeps them.
 */
final class AbilityConstraints {

    private AbilityConstraints() {
    }

    static <T> void checkDeclarations(Map<String, Registry.AbilityEntry<T>> abilities) {
        for (Registry.AbilityEntry<T> ability : abilities.values()) {
            checkRegistered(abilities, ability.requires(), "ability [" + ability.code() + "] requires");
            checkRegistered(abilities, ability.excludes(), "ability [" + ability.code() + "] excludes");
        }
        for (Registry.AbilityEntry<T> ability : abilities.values()) {
            if (ability.requires().contains(ability.code()) || ability.excludes().contains(ability.code())) {
                throw new RegistrationException(String.format("ability [%s] cannot require or exclude itself", ability.code()));
            }
            for (String required : ability.requires()) {
                if (ability.excludes().contains(required)) {
                    throw new RegistrationException(String.format("ability [%s] both requires and excludes ability [%s]", ability.code(), required));
                }
                if (abilities.get(required).excludes().contains(ability.code())) {
                    throw new RegistrationException(String.format("ability [%s] requires ability [%s], which excludes it", ability.code(), required));
                }
            }
        }
    }

    /**
     * @param mounted codes of the abilities the business mounts
     */
    static <T> void checkMounted(String businessCode, Set<String> mounted, Map<String, Registry.AbilityEntry<T>> abilities) {
        for (String abilityCode : mounted) {
            Registry.AbilityEntry<T> ability = abilities.get(abilityCode);
            for (String required : ability.requires()) {
                if (!mounted.contains(required)) {
                    throw new RegistrationException(String.format(
                            "business [%s] mounts ability [%s] which requires ability [%s], but [%s] is not mounted",
                            businessCode, abilityCode, required, required));
                }
            }
            for (String excluded : ability.excludes()) {
                if (mounted.contains(excluded)) {
                    throw new RegistrationException(String.format(
                            "business [%s] mounts ability [%s] which excludes ability [%s], but both are mounted",
                            businessCode, abilityCode, excluded));
                }
            }
        }
    }

    private static void checkRegistered(Map<String, ?> abilities, List<String> codes, String owner) {
        for (String code : codes) {
            if (!abilities.containsKey(code)) {
                throw new RegistrationException(String.format(
                        "%s ability [%s] which is not registered: register it, or add its package to the scan", owner, code));
            }
        }
    }
}
