package io.github.xiaoshicae.extension.spring.boot.hiddentypes;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.NestedExceptionUtils;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A proxy cannot pass on a type that is not public. That would show only when the method is called, so an application that injects
 * such an extension point does not start. Anything that works must not be refused. In a package of its own, because no other test
 * may find these extension points when it scans.
 */
public class HiddenTypesTest {

    interface Money {
    }

    public record Cents(int amount) implements Money {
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
    public interface Shop {
        Money price();

        Money discount();

        Money[] prices();

        int reserve(int count) throws SoldOutException;
    }

    /** Nothing a proxy has a problem with. */
    @ExtensionPoint
    public interface Harmless {
        Receipt print(Money money) throws IOException, HiddenRuntimeException, HiddenFileException;

        static Money free() {
            return new Cents(0);
        }
    }

    interface Priced<R extends Money> {
        R price();
    }

    /** Has a second method that returns {@link Money}, which the compiler adds for callers that only know {@link Priced}. */
    @ExtensionPoint
    public interface PricedInCents extends Priced<Cents> {
        @Override
        Cents price();
    }

    @DefaultImplementation
    public static class Defaults implements Shop, Harmless, PricedInCents {
        @Override
        public Cents price() {
            return new Cents(5);
        }

        @Override
        public Money discount() {
            return new Cents(1);
        }

        @Override
        public Money[] prices() {
            return new Money[0];
        }

        @Override
        public int reserve(int count) throws SoldOutException {
            if (count > 3) {
                throw new SoldOutException();
            }
            return count;
        }

        @Override
        public Receipt print(Money money) throws IOException {
            if (money == null) {
                throw new HiddenRuntimeException();
            }
            if (money.equals(Harmless.free())) {
                throw new HiddenFileException();
            }
            return new Receipt(7);
        }
    }

    @Configuration
    @AutoConfigurationPackage
    static class Application {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(Application.class)
            .withPropertyValues("easy-extension.allow-unknown-business=true");

    static class InAField {
        @ExtensionInject
        Shop shop;
    }

    static class ForAConstructor {
        ForAConstructor(@ExtensionInject Shop shop) {
        }
    }

    static class ForAMethod {
        @Autowired
        void prepare(@ExtensionInject Shop shop) {
        }
    }

    private static String refusal(String where, Class<?> type) {
        String money = Money.class.getName();
        return where + " of [" + type.getName() + "]: @ExtensionInject cannot inject [" + Shop.class.getName() + "]: its methods return or "
                + "throw types that are not public: [" + money + ", " + money + "[], " + SoldOutException.class.getName() + "]. Such a call "
                + "would end in an IllegalAccessError. Make these types public.";
    }

    private void assertDoesNotStart(Class<?> type, String refusal) {
        assertDoesNotStart(runner.withUserConfiguration(type), refusal);
    }

    private static void assertDoesNotStart(ApplicationContextRunner runner, String refusal) {
        runner.run(context -> {
            assertNotNull(context.getStartupFailure(), refusal);
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure());
            assertInstanceOf(BeanCreationException.class, cause);
            assertEquals(refusal, cause.getMessage());
        });
    }

    @Test
    public void testOneWithTypesThatAreNotPublicIsRefused() {
        assertDoesNotStart(InAField.class, refusal("field 'shop'", InAField.class));
        assertDoesNotStart(ForAConstructor.class, refusal("constructor parameter 0", ForAConstructor.class));
        assertDoesNotStart(ForAMethod.class, refusal("method 'prepare' parameter 0", ForAMethod.class));
    }

    /** Spring takes the other constructor. */
    static class ForAnOptionalConstructor {
        final boolean complete;

        @Autowired(required = false)
        ForAnOptionalConstructor(@ExtensionInject Shop shop) {
            complete = true;
        }

        ForAnOptionalConstructor() {
            complete = false;
        }
    }

    /** Like Hibernate with an entity listener: if Spring cannot create it, Hibernate does, and its fields stay {@code null}. */
    static class CreatesWhatSpringCannot {
        CreatesWhatSpringCannot(AutowireCapableBeanFactory factory) {
            assertThrows(BeanCreationException.class, () -> factory.createBean(InAField.class));
        }
    }

    @Test
    public void testTheStartupFailsAlsoIfSomebodyGoesOnWithoutIt() {
        assertDoesNotStart(ForAnOptionalConstructor.class, refusal("constructor parameter 0", ForAnOptionalConstructor.class));
        assertDoesNotStart(CreatesWhatSpringCannot.class, refusal("field 'shop'", InAField.class));
    }

    /** A lazy implementation, and what it depends on, is created when the extension context is built: after all other singletons. */
    private ApplicationContextRunner withDependencyOfALazyImplementation(Class<?> type) {
        return runner.withBean("dependency", type).withInitializer(context -> context.addBeanFactoryPostProcessor(factory -> {
            BeanDefinition implementation = factory.getBeanDefinition(factory.getBeanNamesForType(Defaults.class)[0]);
            implementation.setLazyInit(true);
            implementation.setDependsOn("dependency");
            factory.getBeanDefinition("dependency").setLazyInit(true);
        }));
    }

    @Test
    public void testTheStartupFailsAlsoIfThatHappensWhileTheExtensionContextIsBuilt() {
        assertDoesNotStart(withDependencyOfALazyImplementation(ForAnOptionalConstructor.class),
                refusal("constructor parameter 0", ForAnOptionalConstructor.class));
        assertDoesNotStart(withDependencyOfALazyImplementation(CreatesWhatSpringCannot.class), refusal("field 'shop'", InAField.class));
    }

    private static List<String> errors(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(EasyExtensionAutoConfiguration.class.getPackageName() + ".extension");
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            action.run();
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel() == Level.ERROR).map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Lazy
    static class CreatedLater extends ForAnOptionalConstructor {
        @Autowired(required = false)
        CreatedLater(@ExtensionInject Shop shop) {
            super(shop);
        }

        CreatedLater() {
        }
    }

    @Test
    public void testAfterTheStartupTheLogTells() {
        runner.withUserConfiguration(CreatedLater.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(List.of("[Easy Extension] " + refusal("constructor parameter 0", CreatedLater.class)),
                    errors(() -> assertFalse(context.getBean(CreatedLater.class).complete)));
            AutowireCapableBeanFactory factory = context.getAutowireCapableBeanFactory();
            assertEquals(List.of("[Easy Extension] " + refusal("field 'shop'", InAField.class)),
                    errors(() -> assertThrows(BeanCreationException.class, () -> factory.createBean(InAField.class))));
        });
    }

    /** The constructor gets the proxy, but asks the container for it. */
    static class AsksForSomethingElse {
        @ExtensionInject
        List<Shop> shops;
        @Autowired
        Defaults itsClass;
        @Autowired
        Map<String, Shop> beans;

        AsksForSomethingElse(@ExtensionInject Optional<Shop> optional, ObjectProvider<Shop> provider) {
            assertSame(optional.orElseThrow(), provider.getObject());
        }
    }

    /** Some schedulers look for their jobs like that. It creates all proxies, whether anybody uses them or not. */
    static class LooksAtEveryBean implements SmartInitializingSingleton {
        @Autowired
        ListableBeanFactory factory;

        @Override
        public void afterSingletonsInstantiated() {
            for (String name : factory.getBeanNamesForType(Object.class, false, true)) {
                factory.getBean(name);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static ExtensionContext<Object> extensions(ApplicationContext context) {
        return context.getBean(ExtensionContext.class);
    }

    @Test
    public void testNothingElseIsRefused() {
        runner.withUserConfiguration(LooksAtEveryBean.class, AsksForSomethingElse.class).run(context -> {
            assertNull(context.getStartupFailure());
            AsksForSomethingElse bean = context.getBean(AsksForSomethingElse.class);
            assertTrue(bean.beans.containsValue(bean.itsClass));
            extensions(context).runWith("any", () -> {
                assertEquals(new Cents(5), bean.shops.get(0).price());
                assertThrows(SoldOutException.class, () -> bean.shops.get(0).reserve(4));
                assertEquals(new Cents(5), extensions(context).first(Shop.class).price());
            });
        });
    }

    /** The reason to refuse it. If a JDK can do this one day, nothing has to be refused any more. */
    @Test
    public void testSuchACallFails() {
        runner.run(context -> extensions(context).runWith("any", () -> {
            Shop proxy = extensions(context).proxy(Shop.class);
            assertThrows(IllegalAccessError.class, proxy::price);
            assertThrows(IllegalAccessError.class, proxy::prices);
            assertEquals(3, assertDoesNotThrow(() -> proxy.reserve(3)), "works until the exception is thrown");
            assertThrows(IllegalAccessError.class, () -> proxy.reserve(4));
        }));
    }

    static class UsesWhatWorks {
        @ExtensionInject
        Harmless harmless;
        @ExtensionInject
        PricedInCents priced;
    }

    @Test
    public void testWhatAProxyCanPassOnIsNotRefused() {
        runner.withUserConfiguration(UsesWhatWorks.class).run(context -> {
            assertNull(context.getStartupFailure());
            UsesWhatWorks bean = context.getBean(UsesWhatWorks.class);
            extensions(context).runWith("any", () -> {
                assertEquals(new Receipt(7), assertDoesNotThrow(() -> bean.harmless.print(new Cents(1))));
                assertThrows(HiddenFileException.class, () -> bean.harmless.print(Harmless.free()));
                assertThrows(HiddenRuntimeException.class, () -> bean.harmless.print(null));
                assertEquals(5, bean.priced.price().amount());
            });
        });
    }
}
