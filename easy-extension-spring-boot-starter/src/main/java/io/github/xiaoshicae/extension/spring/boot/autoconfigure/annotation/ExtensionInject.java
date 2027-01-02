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
 * An extension point has to be injected with this annotation, whether it is one or a list. Without it, e.g. with
 * {@code @Autowired} or as a plain constructor parameter, the startup fails: a {@code List<X>} would have the beans of all
 * businesses, whatever the business of the request is. For one particular bean ask for its class or add a
 * {@code @Qualifier}. An implementation that builds on another one does the same, because the proxy could lead back to the
 * implementation itself. For all beans ask for a {@code Map<String, X>}, or for an {@code ObjectProvider<X>} if their order matters.
 * </p>
 * <p>
 * No other type is supported: a {@code Set<X>}, an {@code X[]} or a class fails the startup, too. {@code Optional<X>} and
 * {@code ObjectProvider<X>} parameters are an exception: they contain the proxy of {@code X}. Only the {@code stream()} of an
 * {@code ObjectProvider<X>}, or a loop over it, has all beans of the type. Anything else in them is an error as well, for an
 * {@code ObjectProvider} once it is used. A {@code List<X>} does not need them: it always has the default implementation.
 * </p>
 * <p>
 * For {@code X} itself, the types that its methods return and the checked exceptions that they declare have to be public,
 * otherwise the startup fails: a proxy cannot pass on any other. Nothing else is checked. A {@code List<X>} has the implementations
 * themselves; with an {@code Optional<X>} or {@code ObjectProvider<X>}, only the call of such a method fails.
 * </p>
 */
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ExtensionInject {
}
