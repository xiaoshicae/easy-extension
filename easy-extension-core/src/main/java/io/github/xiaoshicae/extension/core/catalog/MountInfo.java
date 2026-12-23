package io.github.xiaoshicae.extension.core.catalog;

import io.github.xiaoshicae.extension.core.exception.RegistrationException;

/**
 * One slot of a business's precedence order: a mounted ability, or the business itself.
 *
 * @param abilityCode code of the mounted ability; {@code null} for the business itself
 */
public record MountInfo(String abilityCode) {

    /** The business itself. */
    public static MountInfo self() {
        return new MountInfo(null);
    }

    /**
     * A mounted ability.
     *
     * @throws RegistrationException if the code is blank ({@code null} would otherwise read as the business itself)
     */
    public static MountInfo ability(String abilityCode) {
        if (abilityCode == null || abilityCode.isBlank()) {
            throw new RegistrationException("ability code should not be blank");
        }
        return new MountInfo(abilityCode);
    }

    /** Whether this position is the business itself. */
    public boolean isSelf() {
        return abilityCode == null;
    }
}
