package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.catalog.ExtensionCatalog;
import io.github.xiaoshicae.extension.core.catalog.MountInfo;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.core.exception.ResolutionException.Reason;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

import java.util.List;
import java.util.Map;

/**
 * Everything registered, validated and immutable.
 *
 * @param defaults the default implementation of every registered extension point
 */
record Registry<T>(Map<String, AbilityEntry<T>> abilities,
                   Map<String, BusinessEntry<T>> businesses,
                   Map<Class<?>, Provider> defaults,
                   boolean strict,
                   ExtensionCatalog catalog) {

    /**
     * The default implementation of the extension point.
     *
     * @throws ResolutionException if the extension point is not registered
     */
    Provider defaultOf(Class<?> point) {
        Provider provider = point == null ? null : defaults.get(point);
        if (provider == null) {
            throw new ResolutionException(Reason.EXTENSION_NOT_FOUND,
                    String.format("extension point [%s] is not registered", point == null ? null : point.getName()));
        }
        return provider;
    }

    record AbilityEntry<T>(String code, Matcher<T> matcher, Provider provider, List<String> requires, List<String> excludes) {
    }

    /**
     * @param mounts precedence order including the business itself
     */
    record BusinessEntry<T>(String code, Matcher<T> matcher, Provider provider, List<MountInfo> mounts) {
    }
}
