package io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation;


import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects a session-aware extension point proxy.
 * <ul>
 *   <li>{@code @ExtensionInject MyExtension ext} resolves, on every call, to the first matched
 *   implementation of the current session.</li>
 *   <li>{@code @ExtensionInject List<MyExtension> exts} (the element type is required) resolves to all
 *   matched implementations of the current session, in priority order; the default implementation is always the last
 *   element.</li>
 * </ul>
 * Works on fields as well as constructor and method parameters. The injected proxy already resolves on every
 * call, so {@code @Lazy} has no additional effect on it.
 * <p>
 * No other type is supported. A field of another type ({@code Set<X>}, ...) fails the startup. On a parameter the annotation
 * is ignored: Spring injects the beans of the type, whatever the business is. This is logged as a warning and will fail the
 * startup in 6.0. {@code Optional<X>} and {@code ObjectProvider<X>} parameters are an exception that stays: they contain the
 * proxy of {@code X}. Do not wrap a {@code List<X>} that way, it would contain all beans of the type.
 * </p>
 */
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ExtensionInject {
}
