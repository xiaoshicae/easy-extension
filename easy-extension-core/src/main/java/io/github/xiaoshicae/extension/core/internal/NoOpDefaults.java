package io.github.xiaoshicae.extension.core.internal;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

/**
 * No-op default for extension points whose abstract methods all return {@code void}; {@code default} methods run as written.
 */
final class NoOpDefaults {

    private NoOpDefaults() {
    }

    static boolean canBeNoOp(Class<?> point) {
        for (Method method : point.getMethods()) {
            if (Modifier.isAbstract(method.getModifiers()) && method.getReturnType() != void.class) {
                return false;
            }
        }
        return true;
    }

    static Object create(Class<?> point) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "NoOpDefault<" + point.getName() + ">";
                };
            }
            if (method.isDefault()) {
                return invokeDefault(proxy, method, args);
            }
            return null;
        };
        return Proxy.newProxyInstance(point.getClassLoader(), new Class<?>[]{point}, handler);
    }

    /**
     * {@link InvocationHandler#invokeDefault} refuses methods inherited from a package-private interface, even when they
     * were made accessible: those are called through a method handle.
     */
    private static Object invokeDefault(Object proxy, Method method, Object[] args) throws Throwable {
        Class<?> declaring = method.getDeclaringClass();
        if (Modifier.isPublic(declaring.getModifiers())) {
            return InvocationHandler.invokeDefault(proxy, method, args);
        }
        return MethodHandles.privateLookupIn(declaring, MethodHandles.lookup())
                .unreflectSpecial(method, declaring).asFixedArity().bindTo(proxy)
                .invokeWithArguments(args == null ? new Object[0] : args);
    }
}
