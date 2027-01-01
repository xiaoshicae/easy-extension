package io.github.xiaoshicae.extension.spring.boot.hiddentypes;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A proxy cannot pass on a type that is not public. That shows only when the method is called, so it is reported at startup.
 * Tested here because core has no logging backend on its test class path, and in a package of its own because no other test
 * may find these extension points when it scans.
 */
public class HiddenTypesWarningTest {

    record Money(int cents) {
    }

    static class SoldOutException extends Exception {
    }

    static class HiddenRuntimeException extends RuntimeException {
    }

    static class HiddenFileException extends FileNotFoundException {
    }

    protected record Receipt(int number) {
    }

    @ExtensionPoint
    public interface Price {
        Money price();
    }

    @ExtensionPoint
    public interface PriceList {
        Money[] prices();
    }

    @ExtensionPoint
    public interface Stock {
        int reserve(int count) throws SoldOutException;
    }

    /** Nothing a proxy has a problem with. */
    @ExtensionPoint
    public interface Harmless {
        Receipt run(Money money) throws IOException, HiddenRuntimeException, HiddenFileException;

        static Money free() {
            return new Money(0);
        }
    }

    private static <E> ExtensionContext<String> contextOf(Class<E> point, E implementation) {
        return ExtensionContext.<String>builder().strict(false).extensionPoint(point).defaultImplementationFor(point, implementation).build();
    }

    private static <E> List<String> warnings(Class<E> point, E implementation) {
        Logger logger = (Logger) LoggerFactory.getLogger("io.github.xiaoshicae.extension.core.internal.ExtensionPoints");
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            contextOf(point, implementation);
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static String warning(String method, Class<?> point, String hidden) {
        return "[Easy Extension] " + method + "() of extension point [" + point.getName() + "] returns or throws [" + hidden
                + "], which is not public: a call through an injected extension point then fails with an IllegalAccessError, "
                + "for an exception once it is thrown. Make the type public";
    }

    @Test
    public void testAResultThatIsNotPublicIsReported() {
        Price price = () -> new Money(5);
        assertEquals(List.of(warning("price", Price.class, Money.class.getName())), warnings(Price.class, price));
        PriceList prices = () -> new Money[0];
        assertEquals(List.of(warning("prices", PriceList.class, Money.class.getName() + "[]")), warnings(PriceList.class, prices));

        ExtensionContext<String> context = contextOf(Price.class, price);
        context.runWith("any", () -> {
            assertEquals(new Money(5), context.first(Price.class).price(), "without a proxy nothing is wrong");
            assertThrows(IllegalAccessError.class, () -> context.proxy(Price.class).price());
        });
        ExtensionContext<String> listContext = contextOf(PriceList.class, prices);
        listContext.runWith("any", () -> assertThrows(IllegalAccessError.class, () -> listContext.proxy(PriceList.class).prices()));
    }

    @Test
    public void testACheckedExceptionThatIsNotPublicIsReported() {
        Stock stock = count -> {
            if (count > 3) {
                throw new SoldOutException();
            }
            return count;
        };
        assertEquals(List.of(warning("reserve", Stock.class, SoldOutException.class.getName())), warnings(Stock.class, stock));

        ExtensionContext<String> context = contextOf(Stock.class, stock);
        context.runWith("any", () -> {
            assertEquals(3, assertDoesNotThrow(() -> context.proxy(Stock.class).reserve(3)), "works until it is thrown");
            assertThrows(IllegalAccessError.class, () -> context.proxy(Stock.class).reserve(4));
        });
    }

    @Test
    public void testWhatAProxyCanPassOnIsNotReported() {
        Callable<?>[] body = new Callable<?>[1];
        Harmless harmless = money -> {
            try {
                return (Receipt) body[0].call();
            } catch (IOException | RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        };
        assertEquals(List.of(), warnings(Harmless.class, harmless));

        ExtensionContext<String> context = contextOf(Harmless.class, harmless);
        context.runWith("any", () -> {
            Harmless proxy = context.proxy(Harmless.class);
            body[0] = () -> new Receipt(1);
            assertEquals(new Receipt(1), assertDoesNotThrow(() -> proxy.run(Harmless.free())));
            body[0] = () -> {
                throw new HiddenRuntimeException();
            };
            assertThrows(HiddenRuntimeException.class, () -> proxy.run(Harmless.free()));
            body[0] = () -> {
                throw new HiddenFileException();
            };
            assertThrows(HiddenFileException.class, () -> proxy.run(Harmless.free()));
        });
    }
}
