package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.Binding;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Param;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Pay;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.RetailBusiness;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Ship;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.DomainConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.CustomAutowireConfigurer;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Scope;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code @ExtensionInject} is declared for fields and parameters: constructor parameters must receive the same
 * session-aware proxies as fields do (not, for a List, every implementation bean of the type).
 */
public class ExtensionInjectParameterTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(DomainConfig.class);

    public static class Consumer {
        final Ship single;
        final List<Pay> all;

        public Consumer(@ExtensionInject Ship single, @ExtensionInject List<Pay> all) {
            this.single = single;
            this.all = all;
        }
    }

    /** What Lombok's {@code @RequiredArgsConstructor} makes of annotated fields: it does not annotate the parameters. */
    public static class RequiredArgsConsumer {
        @ExtensionInject
        private final Ship single;
        @ExtensionInject
        private final List<Pay> all;

        public RequiredArgsConsumer(Ship single, List<Pay> all) {
            this.single = single;
            this.all = all;
        }
    }

    public static class CollectionConsumer {
        final Set<Pay> set;

        public CollectionConsumer(@ExtensionInject Set<Pay> set) {
            this.set = set;
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testConstructorParametersGetSessionAwareProxies() {
        runner.withUserConfiguration(Consumer.class).run(context -> {
            Consumer consumer = context.getBean(Consumer.class);
            assertTrue(Proxy.isProxyClass(consumer.single.getClass()), "single parameter should be the proxy");
            assertEquals("ExtensionProxyList[" + Pay.class.getName() + "]", consumer.all.toString(),
                    "list parameter should be the all-matched view, not the list of every Pay bean");

            ExtensionContext<Param> extensionContext = context.getBean(ExtensionContext.class);
            try (Binding ignored = extensionContext.bind(new Param("retail"))) {
                assertEquals("fast-ship", consumer.single.ship());
                assertEquals(List.of("retail-pay", "default-pay"), consumer.all.stream().map(Pay::pay).toList());
            }
        });
    }

    @Test
    public void testAnnotatedFinalFieldsReplaceWhatAPlainConstructorReceived() {
        runner.withUserConfiguration(RequiredArgsConsumer.class).run(context -> {
            RequiredArgsConsumer consumer = context.getBean(RequiredArgsConsumer.class);
            assertTrue(Proxy.isProxyClass(consumer.single.getClass()), "the constructor already received the proxy");
            assertEquals("ExtensionProxyList[" + Pay.class.getName() + "]", consumer.all.toString(),
                    "the constructor received every Pay bean, the field has the all-matched view");
        });
    }

    @Test
    public void testUnsupportedParameterTypesKeepPlainSpringInjection() {
        // @ExtensionInject only defines "X" and "List<X>"; on any other type (Set, Collection, ...) parameters
        // used to be injected by Spring by type, and must keep starting up that way
        runner.withUserConfiguration(CollectionConsumer.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.getBean(CollectionConsumer.class).set.contains(context.getBean(RetailBusiness.class)));
        });
    }

    /** Neither an extension point nor a List of one, and one parameter that is. */
    @Scope("prototype")
    public static class UnsupportedConsumer {
        final Object[] injected;

        public UnsupportedConsumer(@ExtensionInject Set<Pay> set, @ExtensionInject Pay[] array, @ExtensionInject RetailBusiness noExtensionPoint,
                                   @ExtensionInject Pay supported, @ExtensionInject Optional<Pay> optional, @ExtensionInject ObjectProvider<Pay> provider) {
            injected = new Object[]{set, array, noExtensionPoint, supported, optional.orElseThrow(), provider.getObject()};
        }
    }

    @Test
    public void testAnIgnoredAnnotationIsReportedOncePerParameter() {
        Logger logger = (Logger) LoggerFactory.getLogger("io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.postprocessor");
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            runner.withUserConfiguration(UnsupportedConsumer.class).run(context -> {
                assertNull(context.getStartupFailure());
                for (int i = 0; i < 3; i++) {
                    Object[] injected = context.getBean(UnsupportedConsumer.class).injected;
                    for (int proxy : new int[]{3, 4, 5}) {
                        assertTrue(Proxy.isProxyClass(injected[proxy].getClass()), "parameter " + proxy);
                    }
                }
            });
        } finally {
            logger.detachAppender(logs);
        }
        List<String> warnings = logs.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
        assertEquals(3, warnings.size(), warnings.toString());
        List<String> types = List.of("java.util.Set<" + Pay.class.getName() + ">", Pay.class.getName() + "[]", RetailBusiness.class.getName());
        for (int i = 0; i < 3; i++) {
            assertTrue(warnings.get(i).contains("parameter " + i + " of public " + UnsupportedConsumer.class.getName() + "("), warnings.get(i));
            assertTrue(warnings.get(i).contains("@ExtensionInject cannot inject [" + types.get(i) + "]: it takes an extension point X or a List<X>"),
                    warnings.get(i));
        }
    }

    public static class SetFieldConsumer {
        @ExtensionInject
        Set<Pay> set;
    }

    @Test
    public void testAFieldOfAnUnsupportedTypeIsAnErrorThatNamesTheAlternatives() {
        runner.withUserConfiguration(SetFieldConsumer.class).run(context -> {
            Throwable failure = context.getStartupFailure();
            assertNotNull(failure);
            assertTrue(failure.getMessage().contains("field [set] of class [" + SetFieldConsumer.class.getName() + "]: @ExtensionInject cannot inject "
                    + "[java.util.Set<" + Pay.class.getName() + ">]: it takes an extension point X or a List<X>. For the implementations that answer "
                    + "the current request use List<X>; for all beans of the type remove @ExtensionInject."), failure.getMessage());
        });
    }

    /** Uses an extension point that is outside of the scanned packages, although a bean implements it. */
    public static class UnscannedConsumer {
        public UnscannedConsumer(@ExtensionInject MinimalConfig.Greeting greeting) {
        }
    }

    public static class UnscannedListConsumer {
        public UnscannedListConsumer(@ExtensionInject List<MinimalConfig.Greeting> greetings) {
        }
    }

    public static class UnscannedFieldConsumer {
        @ExtensionInject
        MinimalConfig.Greeting greeting;
    }

    static class Chicken {
        private final Egg egg;

        Chicken(@Lazy Egg egg) {
            this.egg = egg;
        }
    }

    static class Egg {
        private final Chicken chicken;

        Egg(Chicken chicken) {
            this.chicken = chicken;
        }

        Chicken chicken() {
            return chicken;
        }
    }

    /** The starter replaces the component of Spring that decides about injection points, {@code @Lazy} among others. */
    @Test
    public void testLazyParametersOfTheApplicationStillWork() {
        runner.withBean(Chicken.class).withBean(Egg.class).run(context -> {
            assertNull(context.getStartupFailure());
            Chicken chicken = context.getBean(Chicken.class);
            assertNotSame(context.getBean(Egg.class), chicken.egg);
            assertSame(chicken, chicken.egg.chicken());
        });
    }

    /** A qualifier of the application that does not use Spring's {@code @Qualifier}. */
    @Retention(RetentionPolicy.RUNTIME)
    @interface Backup {
    }

    record Warehouse(String name) {
    }

    record Restore(@Backup Warehouse from) {
    }

    @Configuration
    static class CustomQualifier {
        @Bean
        static CustomAutowireConfigurer qualifierTypes() {
            CustomAutowireConfigurer configurer = new CustomAutowireConfigurer();
            configurer.setCustomQualifierTypes(Set.of(Backup.class));
            return configurer;
        }

        @Bean
        Warehouse north() {
            return new Warehouse("north");
        }

        @Bean
        @Backup
        Warehouse south() {
            return new Warehouse("south");
        }
    }

    /** They are added to the component that the starter replaces. */
    @Test
    public void testQualifierTypesOfTheApplicationStillWork() {
        runner.withUserConfiguration(CustomQualifier.class).withBean(Restore.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals("south", context.getBean(Restore.class).from().name());
        });
    }

    @Test
    public void testAnUnscannedExtensionPointIsAnErrorInsteadOfAnArbitraryImplementation() {
        for (Class<?> consumer : List.of(UnscannedConsumer.class, UnscannedListConsumer.class, UnscannedFieldConsumer.class)) {
            runner.withBean(MinimalConfig.Greeting.class, () -> () -> "hello").withUserConfiguration(consumer).run(context -> {
                Throwable failure = context.getStartupFailure();
                assertNotNull(failure, consumer.getSimpleName());
                assertTrue(failure.getMessage().contains("@ExtensionInject cannot inject ["
                        + MinimalConfig.Greeting.class.getName() + "]: it is not a scanned extension point"), failure.getMessage());
            });
        }
    }
}
