package org.springframework.data.fixture;

import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;

/**
 * Stands in for the resolver that Spring Data installs for repositories that are created lazily or in the background, which is
 * not public. It is recognized by its package. Like that one, it injects one type lazily wherever it is used.
 */
public class LazyTypeResolver extends ContextAnnotationAutowireCandidateResolver {
    private final Class<?> type;

    public LazyTypeResolver(Class<?> type) {
        this.type = type;
    }

    @Override
    protected boolean isLazy(DependencyDescriptor descriptor) {
        return descriptor.getDependencyType() == type || super.isLazy(descriptor);
    }
}
