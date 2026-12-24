package io.github.xiaoshicae.extension.core.internal;

import java.util.Set;

/**
 * An object that implements extension points: what abilities, businesses and default implementations have in common.
 *
 * @param impl      the object to call, possibly a proxy
 * @param userClass the class behind it, which carries annotations and generics
 * @param points    the extension points it answers for
 */
record Provider(Object impl, Class<?> userClass, Set<Class<?>> points) {

    boolean provides(Class<?> point) {
        return points.contains(point);
    }
}
