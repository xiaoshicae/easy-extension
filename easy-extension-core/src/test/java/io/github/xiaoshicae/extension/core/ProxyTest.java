package io.github.xiaoshicae.extension.core;

import io.github.xiaoshicae.extension.core.Fixtures.*;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.core.exception.ResolutionException.Reason;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What a caller sees through {@code proxy(...)} / {@code proxyAll(...)}: the implementation's own exceptions, and
 * bindings that decide who answers.
 */
public class ProxyTest {

    @ExtensionPoint
    public interface Risky {
        String run();

        void fail() throws IOException;
    }

    @DefaultImplementation
    public static class DefaultRisky implements Risky {
        @Override
        public String run() {
            return "default";
        }

        @Override
        public void fail() throws IOException {
            throw new IOException("default io");
        }
    }

    @Business(code = "biz.risky")
    public static class RiskyBusiness implements Matcher<Param>, Risky {
        @Override
        public boolean match(Param param) {
            return "risky".equals(param.tenant());
        }

        @Override
        public String run() {
            throw new IllegalStateException("boom");
        }

        @Override
        public void fail() throws IOException {
            throw new IOException("business io");
        }
    }

    private final ExtensionContext<Param> context = Fixtures.base().extensionPoint(Risky.class)
            .defaultImplementation(new DefaultRisky()).business(new RiskyBusiness())
            .business(new RetailBusiness()).business(new FreshBusiness()).build();

    @Test
    public void testTheProxyAnswersFromTheCurrentBinding() {
        Pay pay = context.proxy(Pay.class);
        try (Binding ignored = context.bind(Param.of("retail"))) {
            assertEquals("retail-pay", pay.pay());
        }
        try (Binding ignored = context.bind(Param.of("fresh"))) {
            assertEquals("fresh-pay", pay.pay());
        }
    }

    @Test
    public void testNestedBindingSwitchesWhoAnswersTemporarily() {
        Pay pay = context.proxy(Pay.class);
        try (Binding outer = context.bind(Param.of("retail"))) {
            try (Binding inner = context.bind(Param.of("fresh"))) {
                assertEquals("fresh-pay", pay.pay());
            }
            assertEquals("retail-pay", pay.pay());
        }
    }

    @Test
    public void testExceptionsOfTheImplementationComeOutAsTheyAre() {
        Risky risky = context.proxy(Risky.class);
        try (Binding ignored = context.bind(Param.of("risky"))) {
            IllegalStateException unchecked = assertThrows(IllegalStateException.class, risky::run);
            assertEquals("boom", unchecked.getMessage());
            IOException declared = assertThrows(IOException.class, risky::fail);
            assertEquals("business io", declared.getMessage());
        }
    }

    @Test
    public void testCallingWithoutABindingIsAResolutionException() {
        Pay pay = context.proxy(Pay.class);
        ResolutionException e = assertThrows(ResolutionException.class, pay::pay);
        assertEquals(Reason.NO_BINDING, e.reason());
    }

    @Test
    public void testObjectMethodsNeverNeedABinding() {
        Pay pay = context.proxy(Pay.class);
        assertEquals("ExtensionProxy[" + Pay.class.getName() + "]", pay.toString());
        assertEquals(System.identityHashCode(pay), pay.hashCode());
        assertEquals(pay, pay);
        assertNotEquals(pay, context.proxy(Pay.class));
    }

    @Test
    public void testOnlyRegisteredExtensionPointsCanBeProxied() {
        ResolutionException e = assertThrows(ResolutionException.class, () -> context.proxy(Runnable.class));
        assertEquals(ResolutionException.Reason.EXTENSION_NOT_FOUND, e.reason());
        assertEquals("extension point [java.lang.Runnable] is not registered", e.getMessage());
        assertThrows(ResolutionException.class, () -> context.proxyAll(Runnable.class));
    }

    @Test
    public void testProxyAllIsAListViewOfTheCurrentBinding() {
        List<Pay> all = context.proxyAll(Pay.class);

        // no binding: only toString is safe, e.g. for logging
        assertEquals("ExtensionProxyList[" + Pay.class.getName() + "]", all.toString());
        ResolutionException e = assertThrows(ResolutionException.class, all::size);
        assertEquals(Reason.NO_BINDING, e.reason());

        try (Binding ignored = context.bind(Param.of("fresh", "alipay"))) {
            assertEquals(3, all.size());
            assertEquals(List.of("ability-alipay", "fresh-pay", "default-pay"), all.stream().map(Pay::pay).toList());
            assertEquals("fresh-pay", all.get(1).pay());
            // it behaves like the list it reflects
            assertEquals(context.all(Pay.class), all);
            assertEquals(context.all(Pay.class).hashCode(), all.hashCode());
            assertThrows(UnsupportedOperationException.class, () -> all.add(new DefaultPay()));
        }
        try (Binding ignored = context.bind(Param.of("retail"))) {
            assertEquals(2, all.size());
        }
    }

    @Test
    public void testProxyAllListOperationsWorkOnOneSnapshot() {
        List<Pay> all = context.proxyAll(Pay.class);

        try (Binding b = context.bind(Param.of("retail"))) {
            Pay first = all.get(0);
            assertTrue(all.contains(first));
            assertEquals(0, all.indexOf(first));
            assertEquals(all.size() - 1, all.lastIndexOf(all.get(all.size() - 1)));
            assertEquals(context.current().all(Pay.class), all);
            assertEquals(context.current().all(Pay.class).hashCode(), all.hashCode());
            assertEquals(all.size(), all.subList(0, all.size()).size());
            assertEquals(all.size(), all.toArray().length);
            assertTrue(all.containsAll(List.of(first)));
        }
    }

    // ---- implementations that call extension points

    @ExtensionPoint
    public interface Fee {
        /** Calls itself {@code depth} times through the proxy, forever if negative. */
        int fee(int depth);
    }

    @DefaultImplementation
    public static class DefaultFee implements Fee {
        Fee next;
        int swallowed;

        @Override
        public int fee(int depth) {
            if (depth == 0) {
                return 0;
            }
            try {
                return 1 + next.fee(depth - 1);
            } catch (Exception e) {
                swallowed++;
                return -1000;
            }
        }
    }

    private static ExtensionContext<Param> withFee(DefaultFee implementation) {
        ExtensionContext<Param> context = Fixtures.base().extensionPoint(Fee.class)
                .defaultImplementation(DefaultImplementationDefinition.of(implementation)).strict(false).build();
        implementation.next = context.proxy(Fee.class);
        return context;
    }

    @Test
    public void testAnImplementationThatEndlesslyCallsItselfIsExplained() {
        DefaultFee implementation = new DefaultFee();
        withFee(implementation).runWith(Param.of("nobody"), () -> {
            for (int i = 0; i < 3; i++) { // a failure must not count for the calls after it
                StackOverflowError e = assertThrows(StackOverflowError.class, () -> implementation.next.fee(-1));
                assertEquals("nested calls of extension points, among them fee() of [" + Fee.class.getName() + "] answered by ["
                        + DefaultFee.class.getName() + "]: an implementation that calls the extension point it implements, directly or "
                        + "through others, gets itself back. To build on another implementation, inject that one by its class, or by bean "
                        + "name if it is a lambda", e.getMessage());
                assertInstanceOf(StackOverflowError.class, e.getCause(), "the stack trace that shows the recursion");
                assertNull(e.getCause().getCause(), "explained once");
                assertEquals(3, implementation.next.fee(3));
            }
        });
        assertEquals(0, implementation.swallowed, "no catch (Exception e) turns it into a result");
    }

    @Test
    public void testARecursionThatEndsMayBeDeep() {
        DefaultFee implementation = new DefaultFee();
        withFee(implementation).runWith(Param.of("nobody"), () -> assertEquals(200, implementation.next.fee(200)));
    }

    /** The innermost implementation overflows the stack by itself. */
    public static class BrokenFee extends DefaultFee {
        @Override
        public int fee(int depth) {
            return depth == 0 ? endless(1) : super.fee(depth);
        }

        private static int endless(int depth) {
            return 1 + endless(depth + 1);
        }
    }

    @Test
    public void testAnOverflowWithinAnImplementationIsLeftAlone() {
        BrokenFee implementation = new BrokenFee();
        withFee(implementation).runWith(Param.of("nobody"), () -> {
            for (int calls : new int[]{0, 3, 4, 5, 20}) { // however many calls through the proxy lead to it
                StackOverflowError e = assertThrows(StackOverflowError.class, () -> implementation.next.fee(calls));
                assertNull(e.getMessage(), "nested calls: " + calls);
                assertNull(e.getCause());
            }
        });
    }

    @Test
    public void testCallsThatFailDoNotCountAsNested() {
        Risky risky = context.proxy(Risky.class);
        try (Binding ignored = context.bind(Param.of("risky"))) {
            for (int i = 0; i < 1000; i++) {
                assertEquals("boom", assertThrows(IllegalStateException.class, risky::run).getMessage());
            }
        }
        for (int i = 0; i < 1000; i++) { // not even without a binding
            assertEquals(Reason.NO_BINDING, assertThrows(ResolutionException.class, risky::run).reason());
        }
        try (Binding ignored = context.bind(Param.of("retail"))) {
            assertEquals("default", risky.run());
        }
    }

    /** Not public: other packages reach its methods only through the extension points below. */
    interface HiddenParent {
        String inherited();
    }

    @ExtensionPoint
    public interface PublicChild extends HiddenParent {
    }

    @DefaultImplementation
    public static class DefaultPublicChild implements PublicChild {
        @Override
        public String inherited() {
            return "default";
        }
    }

    interface HiddenHook {
        default void before(List<String> calls) {
            calls.add("before");
        }

        default void failing(String... reasons) throws IOException {
            throw new IOException(String.join(",", reasons));
        }

        void after();
    }

    @ExtensionPoint
    public interface PublicHook extends HiddenHook {
    }

    @Test
    public void testMethodsOfAPackagePrivateParentInterfaceCanBeCalled() {
        ExtensionContext<Param> context = Fixtures.base().extensionPoint(PublicChild.class)
                .defaultImplementation(new DefaultPublicChild()).strict(false).build();
        assertEquals("default", context.callWith(Param.of("nobody"), () -> context.proxy(PublicChild.class).inherited()));
    }

    @Test
    public void testTheNoOpDefaultRunsDefaultMethodsOfAPackagePrivateParentInterface() {
        ExtensionContext<Param> context = Fixtures.base().extensionPoint(PublicHook.class).strict(false).build();
        List<String> calls = new ArrayList<>();
        context.runWith(Param.of("nobody"), () -> {
            context.proxy(PublicHook.class).before(calls);
            context.proxy(PublicHook.class).after();
        });
        assertEquals(List.of("before"), calls);
        try (Binding ignored = context.bind(Param.of("nobody"))) {
            assertEquals("a,b", assertThrows(IOException.class, () -> context.proxy(PublicHook.class).failing("a", "b")).getMessage());
        }
    }
}
