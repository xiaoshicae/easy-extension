package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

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
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.CustomAutowireConfigurer;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.NestedExceptionUtils;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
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

    /** They contain the proxy. */
    public static class WrappedConsumer {
        final List<Object> injected;

        public WrappedConsumer(@ExtensionInject Optional<Pay> optional, @ExtensionInject ObjectProvider<Pay> provider) {
            injected = List.of(optional.orElseThrow(), provider.getObject());
        }
    }

    @Test
    public void testAnOptionalAndAnObjectProviderContainTheProxy() {
        runner.withUserConfiguration(WrappedConsumer.class).run(context ->
                context.getBean(WrappedConsumer.class).injected.forEach(injected -> assertSame(context.getBean(Pay.class), injected)));
    }

    public static class SetConsumer {
        public SetConsumer(@ExtensionInject Set<Pay> set) {
        }
    }

    public static class ArrayConsumer {
        public ArrayConsumer(@ExtensionInject Pay[] array) {
        }
    }

    public static class ClassConsumer {
        public ClassConsumer(@ExtensionInject RetailBusiness noExtensionPoint) {
        }
    }

    public static class RawListConsumer {
        public RawListConsumer(@ExtensionInject @SuppressWarnings("rawtypes") List list) {
        }
    }

    public static class OptionalListConsumer {
        public OptionalListConsumer(@ExtensionInject Optional<List<Pay>> optional) {
        }
    }

    public static class OptionalRawListConsumer {
        public OptionalRawListConsumer(@ExtensionInject @SuppressWarnings("rawtypes") Optional<List> optional) {
        }
    }

    public static class OptionalClassConsumer {
        public OptionalClassConsumer(@ExtensionInject Optional<RetailBusiness> optional) {
        }
    }

    public static class UsedProviderConsumer {
        public UsedProviderConsumer(@ExtensionInject ObjectProvider<Map<String, Pay>> provider) {
            provider.getIfAvailable();
        }
    }

    public static class SetOrNothingConsumer {
        @Autowired(required = false)
        public SetOrNothingConsumer(@ExtensionInject Set<Pay> set) {
        }

        public SetOrNothingConsumer() {
        }
    }

    public static class OptionalListOrNothingConsumer {
        @Autowired(required = false)
        public OptionalListOrNothingConsumer(@ExtensionInject Optional<List<Pay>> optional) {
        }

        public OptionalListOrNothingConsumer() {
        }
    }

    /** Spring would inject the beans of the type, whatever the business is. */
    @Test
    public void testAParameterOfAnUnsupportedTypeIsAnError() {
        Map.of(SetConsumer.class, "java.util.Set<" + Pay.class.getName() + ">", ArrayConsumer.class, Pay.class.getName() + "[]",
                ClassConsumer.class, RetailBusiness.class.getName(), RawListConsumer.class, "java.util.List<?>",
                SetOrNothingConsumer.class, "java.util.Set<" + Pay.class.getName() + ">",
                OptionalListConsumer.class, "java.util.Optional<java.util.List<" + Pay.class.getName() + ">>",
                OptionalListOrNothingConsumer.class, "java.util.Optional<java.util.List<" + Pay.class.getName() + ">>",
                OptionalRawListConsumer.class, "java.util.Optional<java.util.List<?>>",
                OptionalClassConsumer.class, "java.util.Optional<" + RetailBusiness.class.getName() + ">",
                UsedProviderConsumer.class, ObjectProvider.class.getName() + "<java.util.Map<java.lang.String, " + Pay.class.getName() + ">>"
        ).forEach((consumer, type) ->
                runner.withUserConfiguration(consumer).run(context -> {
                    assertNotNull(context.getStartupFailure(), consumer.getSimpleName());
                    Throwable cause = NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure());
                    assertInstanceOf(BeanCreationException.class, cause);
                    assertTrue(cause.getMessage().startsWith("constructor parameter 0 of [" + consumer.getName() + "]: " + unsupported(type)),
                            cause.getMessage());
                }));
    }

    public static class ListProviderConsumer {
        final ObjectProvider<List<Pay>> provider;

        public ListProviderConsumer(@ExtensionInject ObjectProvider<List<Pay>> provider) {
            this.provider = provider;
        }
    }

    /** Spring looks for what is in an {@code ObjectProvider} when it is asked for it, and not before. */
    @Test
    public void testAnObjectProviderOfAnUnsupportedTypeIsAnErrorOnceItIsUsed() {
        runner.withUserConfiguration(ListProviderConsumer.class).run(context -> {
            assertNull(context.getStartupFailure());
            ObjectProvider<List<Pay>> provider = context.getBean(ListProviderConsumer.class).provider;
            for (Executable use : List.<Executable>of(provider::getObject, provider::getIfAvailable, provider::getIfUnique, provider::stream)) {
                BeanCreationException e = assertThrows(BeanCreationException.class, use);
                assertTrue(e.getMessage().startsWith("constructor parameter 0 of [" + ListProviderConsumer.class.getName() + "]: "
                        + unsupported(ObjectProvider.class.getName() + "<java.util.List<" + Pay.class.getName() + ">>")), e.getMessage());
            }
        });
    }

    public static class OptionalUnscannedConsumer {
        final List<Optional<?>> optionals;
        final List<ObjectProvider<?>> providers;

        public OptionalUnscannedConsumer(@ExtensionInject Optional<MinimalConfig.Greeting> one,
                                         @ExtensionInject Optional<List<MinimalConfig.Greeting>> several,
                                         @ExtensionInject ObjectProvider<MinimalConfig.Greeting> provider,
                                         @ExtensionInject ObjectProvider<List<MinimalConfig.Greeting>> listProvider) {
            optionals = List.of(one, several);
            providers = List.of(provider, listProvider);
        }
    }

    /** That is what they are for: a library may use an extension point that not every application has. */
    @Test
    public void testAnOptionalAndAnObjectProviderAreEmptyWithoutTheExtensionPoint() {
        runner.withUserConfiguration(OptionalUnscannedConsumer.class).run(context -> {
            assertNull(context.getStartupFailure());
            OptionalUnscannedConsumer consumer = context.getBean(OptionalUnscannedConsumer.class);
            consumer.optionals.forEach(optional -> assertTrue(optional.isEmpty()));
            consumer.providers.forEach(provider -> assertNull(provider.getIfAvailable()));
        });
    }

    private static String unsupported(String type) {
        return "@ExtensionInject cannot inject [" + type + "]: it takes an extension point X or a List<X>. For the implementations that answer "
                + "the current request use List<X>; for all beans use a Map<String, X> without @ExtensionInject; for a type that is no "
                + "extension point remove @ExtensionInject.";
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
            assertTrue(failure.getMessage().contains("field [set] of class [" + SetFieldConsumer.class.getName() + "]: "
                    + unsupported("java.util.Set<" + Pay.class.getName() + ">")), failure.getMessage());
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
