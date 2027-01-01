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
import java.lang.reflect.UndeclaredThrowableException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What a caller sees through {@code proxy(...)}: the implementation's own exceptions, and bindings that decide who answers.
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

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void throwUndeclared(Throwable throwable) throws T {
        throw (T) throwable;
    }

    @Test
    public void testWhatTheProxyDoesWithThrowablesTheMethodDoesNotDeclare() {
        Throwable[] thrown = new Throwable[1];
        ExtensionContext<Param> context = ExtensionContext.<Param>builder().strict(false).extensionPoint(Pay.class)
                .defaultImplementationFor(Pay.class, () -> {
                    ProxyTest.<RuntimeException>throwUndeclared(thrown[0]); // what Lombok's @SneakyThrows does
                    return null;
                }).build();
        Pay pay = context.proxy(Pay.class);

        context.runWith(Param.of("any"), () -> {
            thrown[0] = new NoClassDefFoundError("x");
            assertSame(thrown[0], assertThrows(NoClassDefFoundError.class, pay::pay));
            thrown[0] = new IOException("disk"); // the one thing a JDK proxy cannot rethrow
            assertSame(thrown[0], assertThrows(UndeclaredThrowableException.class, pay::pay).getCause());
        });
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

    // ---- every kind of method an extension point may have

    public interface Converter<I, O> {
        O convert(I input);
    }

    @ExtensionPoint
    public interface Pricing extends Converter<String, Integer> {
        int sum(int... amounts);

        long scaled(long amount, double factor);

        boolean accepts(String[] names, List<? extends Number> numbers);

        void collect(List<String> target);

        String find(String key);

        default String describe(String key) {
            return "<" + find(key) + ">";
        }

        static String unit() {
            return "cent";
        }
    }

    @DefaultImplementation
    public static class DefaultPricing implements Pricing {
        @Override
        public Integer convert(String input) {
            return Integer.valueOf(input);
        }

        @Override
        public int sum(int... amounts) {
            return IntStream.of(amounts).sum();
        }

        @Override
        public long scaled(long amount, double factor) {
            return Math.round(amount * factor);
        }

        @Override
        public boolean accepts(String[] names, List<? extends Number> numbers) {
            return names.length == numbers.size();
        }

        @Override
        public void collect(List<String> target) {
            target.add(Pricing.unit());
        }

        @Override
        public String find(String key) {
            return "known".equals(key) ? "value" : null;
        }
    }

    @Test
    public void testEveryKindOfMethodGoesThroughTheProxy() {
        ExtensionContext<Param> context = Fixtures.base().extensionPoint(Pricing.class)
                .defaultImplementation(new DefaultPricing()).strict(false).build();
        Pricing pricing = context.proxy(Pricing.class);
        Converter<String, Integer> converter = pricing;

        context.runWith(Param.of("nobody"), () -> {
            assertEquals(0, pricing.sum());
            assertEquals(6, pricing.sum(1, 2, 3));
            assertEquals(15L, pricing.scaled(10, 1.5));
            assertTrue(pricing.accepts(new String[]{"a"}, List.of(1)));
            assertEquals(42, converter.convert("42"), "through the bridge method of the generic parent");
            assertNull(pricing.find("unknown"));
            assertEquals("<value>", pricing.describe("known"), "a default method runs on the implementation");
            List<String> target = new ArrayList<>();
            pricing.collect(target);
            assertEquals(List.of("cent"), target);
            assertEquals("For input string: \"x\"", assertThrows(NumberFormatException.class, () -> converter.convert("x")).getMessage());
        });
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

        /** Needs more room per call, which leaves fewer calls on the stack. */
        static int endless(long a, long b, long c, long d, long e, long f) {
            long x = a * b + c, y = d * e + f, z = a ^ f;
            return (int) (endless(b, c, d, e, f, a) + x + y + z);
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

    @ExtensionPoint
    public interface Step1 {
        int run();
    }

    @ExtensionPoint
    public interface Step2 {
        int run();
    }

    @ExtensionPoint
    public interface Step3 {
        int run();
    }

    @ExtensionPoint
    public interface Step4 {
        int run();
    }

    @ExtensionPoint
    public interface Step5 {
        int run();
    }

    @Test
    public void testAnOverflowIsNotBlamedOnExtensionPointsThatAreCalledOnce() throws InterruptedException {
        AtomicReference<ExtensionContext<Param>> context = new AtomicReference<>();
        context.set(ExtensionContext.<Param>builder().strict(false)
                .extensionPoint(Step1.class, Step2.class, Step3.class, Step4.class, Step5.class)
                .defaultImplementationFor(Step1.class, () -> context.get().proxy(Step2.class).run())
                .defaultImplementationFor(Step2.class, () -> context.get().proxy(Step3.class).run())
                .defaultImplementationFor(Step3.class, () -> context.get().proxy(Step4.class).run())
                .defaultImplementationFor(Step4.class, () -> context.get().proxy(Step5.class).run())
                .defaultImplementationFor(Step5.class, () -> BrokenFee.endless(1, 2, 3, 4, 5, 6)).build());
        AtomicReference<StackOverflowError> seen = new AtomicReference<>();
        // so small a stack that its trace still shows all five calls of extension points
        Thread thread = new Thread(null, () -> context.get().runWith(Param.of("any"),
                () -> seen.set(assertThrows(StackOverflowError.class, () -> context.get().proxy(Step1.class).run()))), "small stack", 256 * 1024);
        thread.start();
        thread.join();

        assertNull(seen.get().getMessage());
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
