package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.DependencyDescriptor;

/**
 * Keeps a refused injection point from going unnoticed. Not everybody who creates a bean passes the error on: Spring takes
 * another constructor if the class has one, and Hibernate creates an entity listener by itself, without what it injects. The
 * application must not start like that, and after the startup the log is the only place that tells.
 */
final class Refusals {
    private static final Logger logger = LoggerFactory.getLogger(Refusals.class);
    private volatile BeanCreationException last;

    /** @return the exception to throw */
    BeanCreationException add(DependencyDescriptor injectionPoint, String reason) {
        BeanCreationException refusal = new BeanCreationException(injectionPoint + " of ["
                + injectionPoint.getMember().getDeclaringClass().getName() + "]: " + reason);
        logger.error("[Easy Extension] {}", refusal.getMessage());
        last = refusal;
        return refusal;
    }

    /** For the end of the startup, when all singletons are there. */
    void failIfAny() {
        if (last != null) {
            throw last;
        }
    }
}
