package io.github.xiaoshicae.extension.core.internal;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.AbstractList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;
import java.util.Spliterator;
import java.util.function.Consumer;

/**
 * The proxies behind {@link ExtensionContext#proxy(Class)} and {@link ExtensionContext#proxyAll(Class)}.
 * They are bound to the context they are created from, so a wrapping context gets proxies bound to the wrapper.
 */
public final class ExtensionProxies {
    /**
     * The nested call that explains a stack overflow on its way up: there is room to build the message again, and calls of
     * different extension points rarely nest this deep.
     */
    private static final int EXPLAINING_CALL = 5;
    /** How many calls through a proxy, of any extension point, are running inside each other on this thread. */
    private static final ThreadLocal<int[]> NESTED_CALLS = ThreadLocal.withInitial(() -> new int[1]);

    private ExtensionProxies() {
    }

    /**
     * A proxy of {@code point} that forwards every call to {@code context.first(point)}.
     */
    @SuppressWarnings("unchecked")
    public static <E> E proxy(ExtensionContext<?> context, Class<E> point) {
        return (E) Proxy.newProxyInstance(point.getClassLoader(), new Class<?>[]{point}, new FirstHandler(context, point));
    }

    /**
     * A read-only list view that always reflects {@code context.all(point)}.
     */
    public static <E> List<E> proxyAll(ExtensionContext<?> context, Class<E> point) {
        return new AllList<>(context, point);
    }

    /**
     * An extension point is public, but may inherit methods from a package-private interface, which reflection refuses
     * to call from here unless told otherwise.
     */
    private static Method callable(Method method) {
        if (!Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
            method.trySetAccessible();
        }
        return method;
    }

    /**
     * Whether calls through a proxy are part of what repeats, i.e. one method of a proxy is among the innermost calls twice.
     * If a method of the application calls itself, the stack trace holds little else; on a small stack also the extension
     * points that were called on the way there, each of them once.
     */
    private static boolean repeatsProxyCalls(StackOverflowError overflow) {
        StackTraceElement[] frames = overflow.getStackTrace();
        Set<String> proxyMethods = new HashSet<>();
        for (int i = 1; i < frames.length; i++) {
            if (frames[i - 1].getClassName().equals(FirstHandler.class.getName())
                    && !proxyMethods.add(frames[i].getClassName() + "." + frames[i].getMethodName())) {
                return true;
            }
        }
        return false;
    }

    /** The same error with an explanation; the calls that repeat are in the stack trace of its cause. */
    private static StackOverflowError explained(StackOverflowError overflow, Method method, Class<?> point, Object target) {
        StackOverflowError explained = new StackOverflowError(String.format(
                "nested calls of extension points, among them %s() of [%s] answered by [%s]: an implementation that calls the extension "
                        + "point it implements, directly or through others, gets itself back. To build on another implementation, inject "
                        + "that one by its class, or by bean name if it is a lambda", method.getName(), point.getName(), target.getClass().getName()));
        explained.initCause(overflow);
        return explained;
    }

    /**
     * Forwards each call to the first implementation of the current binding and rethrows what that implementation threw.
     * {@code toString/hashCode/equals} never need a binding.
     */
    private static final class FirstHandler implements InvocationHandler {
        private final ExtensionContext<?> context;
        private final Class<?> point;

        FirstHandler(ExtensionContext<?> context, Class<?> point) {
            this.context = context;
            this.point = point;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> "ExtensionProxy[" + point.getName() + "]";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.toString());
                };
            }
            Object target = context.first(point);
            int[] nested = NESTED_CALLS.get();
            nested[0]++;
            try {
                return callable(method).invoke(target, args);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof StackOverflowError overflow && nested[0] == EXPLAINING_CALL && repeatsProxyCalls(overflow)) {
                    throw explained(overflow, method, point, target);
                }
                throw e.getCause();
            } finally {
                nested[0]--;
            }
        }
    }

    /**
     * Read-only list view of {@code context.all(point)}. Every operation resolves the current binding once and works on
     * that snapshot; successive calls (e.g. {@code size()} then {@code get(i)}) may see different snapshots.
     */
    private static final class AllList<E> extends AbstractList<E> {
        private final ExtensionContext<?> context;
        private final Class<E> point;

        AllList(ExtensionContext<?> context, Class<E> point) {
            this.context = context;
            this.point = point;
        }

        private List<E> snapshot() {
            return context.all(point);
        }

        @Override
        public E get(int index) {
            return snapshot().get(index);
        }

        @Override
        public int size() {
            return snapshot().size();
        }

        @Override
        public Iterator<E> iterator() {
            return snapshot().iterator();
        }

        @Override
        public ListIterator<E> listIterator(int index) {
            return snapshot().listIterator(index);
        }

        @Override
        public List<E> subList(int fromIndex, int toIndex) {
            return snapshot().subList(fromIndex, toIndex);
        }

        @Override
        public boolean contains(Object o) {
            return snapshot().contains(o);
        }

        @Override
        public boolean containsAll(Collection<?> c) {
            return snapshot().containsAll(c);
        }

        @Override
        public int indexOf(Object o) {
            return snapshot().indexOf(o);
        }

        @Override
        public int lastIndexOf(Object o) {
            return snapshot().lastIndexOf(o);
        }

        @Override
        public Object[] toArray() {
            return snapshot().toArray();
        }

        @Override
        public <A> A[] toArray(A[] a) {
            return snapshot().toArray(a);
        }

        @Override
        public Spliterator<E> spliterator() {
            return snapshot().spliterator();
        }

        @Override
        public void forEach(Consumer<? super E> action) {
            snapshot().forEach(action);
        }

        @Override
        public boolean equals(Object o) {
            return o == this || snapshot().equals(o);
        }

        @Override
        public int hashCode() {
            return snapshot().hashCode();
        }

        @Override
        public String toString() {
            try {
                return snapshot().toString();
            } catch (ResolutionException e) {
                if (e.reason() == ResolutionException.Reason.NO_BINDING) {
                    return "ExtensionProxyList[" + point.getName() + "]";
                }
                throw e;
            }
        }
    }
}
