package io.github.xiaoshicae.extension.core;

import io.github.xiaoshicae.extension.core.Fixtures.*;
import io.github.xiaoshicae.extension.core.catalog.ExtensionCatalog;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ExtensionContext} is an interface that applications may implement, e.g. to count the bindings. Whoever implements
 * the abstract methods only gets the rest from the {@code default} methods.
 */
public class DecoratedContextTest {

    private static final class Decorated implements ExtensionContext<Param> {
        private final ExtensionContext<Param> delegate = Fixtures.base().business(new RetailBusiness()).build();
        private int bound;

        @Override
        public Resolution resolve(Param param) {
            return delegate.resolve(param);
        }

        @Override
        public Binding bind(Param param) {
            bound++;
            return delegate.bind(param);
        }

        @Override
        public Binding bind(Resolution resolution) {
            bound++;
            return delegate.bind(resolution);
        }

        @Override
        public Resolution current() {
            return delegate.current();
        }

        @Override
        public void clear() {
            delegate.clear();
        }

        @Override
        public ExtensionCatalog catalog() {
            return delegate.catalog();
        }
    }

    private final Decorated context = new Decorated();

    @Test
    public void testTheShortcutsAnswerFromTheCurrentBinding() {
        Pay pay = context.proxy(Pay.class);
        List<Pay> all = context.proxyAll(Pay.class);

        context.runWith(Param.of("retail", "alipay"), () -> {
            assertEquals("retail-pay", pay.pay());
            assertEquals(3, all.size());
            assertEquals("retail-pay", context.first(Pay.class).pay());
            assertEquals(3, context.all(Pay.class).size());
            assertEquals("retail-pay", context.invoke(Pay.class, Pay::pay));
            assertEquals(List.of("retail-pay", "ability-alipay", "default-pay"), context.invokeAll(Pay.class, Pay::pay));
            assertEquals(">retail-pay>ability-alipay>default-pay", context.invokeReduce(Pay.class, Pay::pay, "", (a, b) -> a + ">" + b));
        });
        assertEquals(1, context.bound);
    }

    @Test
    public void testIsBoundFollowsTheBinding() {
        assertFalse(context.isBound());
        assertTrue(context.callWith(Param.of("retail"), context::isBound));
        assertFalse(context.isBound());
    }

    @Test
    public void testIsBoundHidesNoOtherFailure() {
        ResolutionException failure = new ResolutionException(ResolutionException.Reason.EXTENSION_NOT_FOUND, "broken");
        ExtensionContext<Param> broken = new ExtensionContext<>() {
            @Override
            public Resolution resolve(Param param) {
                throw failure;
            }

            @Override
            public Binding bind(Param param) {
                throw failure;
            }

            @Override
            public Binding bind(Resolution resolution) {
                throw failure;
            }

            @Override
            public Resolution current() {
                throw failure;
            }

            @Override
            public void clear() {
                throw failure;
            }

            @Override
            public ExtensionCatalog catalog() {
                throw failure;
            }
        };
        assertSame(failure, assertThrows(ResolutionException.class, broken::isBound));
    }

    @Test
    public void testWrapHandsTheBindingOver() throws InterruptedException {
        AtomicReference<String> answer = new AtomicReference<>();
        Runnable task = context.callWith(Param.of("retail"), () -> context.wrap(() -> answer.set(context.first(Pay.class).pay())));
        Thread thread = new Thread(task);
        thread.start();
        thread.join();
        assertEquals("retail-pay", answer.get());
    }
}
