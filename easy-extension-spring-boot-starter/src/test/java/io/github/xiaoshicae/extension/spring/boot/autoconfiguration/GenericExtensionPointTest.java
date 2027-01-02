package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.genericfixture.GenericConfig;
import io.github.xiaoshicae.extension.spring.boot.genericfixture.GenericConfig.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * For an injection point {@code Price<Order>} Spring prefers the bean that declares exactly that, e.g. one business. An
 * extension point must be answered by the business of the request instead, whatever its type argument is.
 */
public class GenericExtensionPointTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(GenericConfig.class);

    /** Every way to ask for one {@code Price<Order>}. */
    static class Consumer {
        final Map<String, Price<Order>> injected = new LinkedHashMap<>();
        @ExtensionInject
        private Price<Order> annotatedField;

        Consumer(Optional<Price<Order>> optional, ObjectProvider<Price<Order>> provider, @ExtensionInject Price<Order> annotated,
                 @ExtensionInject Optional<Price<Order>> annotatedOptional, @ExtensionInject ObjectProvider<Price<Order>> annotatedProvider) {
            injected.put("optional", optional.orElseThrow());
            injected.put("provider", provider.getObject());
            injected.put("unique", provider.getIfUnique());
            injected.put("annotated", annotated);
            injected.put("annotated optional", annotatedOptional.orElseThrow());
            injected.put("annotated provider", annotatedProvider.getObject());
        }

        Map<String, Price<Order>> all() {
            injected.put("annotated field", annotatedField);
            return injected;
        }
    }

    @Test
    public void testEveryBusinessGetsItsOwnImplementation() {
        for (String profile : List.of("", GenericConfig.SECOND_BUSINESS)) {
            runner.withPropertyValues("spring.profiles.active=" + profile).withUserConfiguration(Consumer.class).run(spring -> {
                assertNull(spring.getStartupFailure(), profile);
                spring.getBean(Consumer.class).all().forEach((how, price) -> {
                    assertEquals("retail price", price(spring, "retail", price), how);
                    assertEquals("default price", price(spring, "fresh", price), how);
                });
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static String price(ApplicationContext spring, String code, Price<Order> price) {
        return ((ExtensionContext<String>) spring.getBean(ExtensionContext.class)).callWith(code, () -> price.price(new Order(1)));
    }

    static class PlainConsumer {
        PlainConsumer(Price<Order> price) {
        }
    }

    static class PlainListConsumer {
        PlainListConsumer(List<Price<Order>> prices) {
        }
    }

    static class PlainArrayConsumer {
        PlainArrayConsumer(Price<Order>[] prices) {
        }
    }

    @Test
    public void testItHasToBeAnnotatedLikeAnyOther() {
        for (Class<?> consumer : List.of(PlainConsumer.class, PlainListConsumer.class, PlainArrayConsumer.class)) {
            runner.withUserConfiguration(consumer).run(spring -> {
                Throwable failure = spring.getStartupFailure();
                assertNotNull(failure, consumer.getSimpleName());
                assertTrue(failure.getMessage().contains("constructor parameter 0 of [" + consumer.getName() + "]: inject the extension point ["
                        + Price.class.getName() + "] with @ExtensionInject."), failure.getMessage());
            });
        }
    }

    static class OtherType {
        @ExtensionInject
        Price<String> price;
    }

    /** {@code Price} is one extension point: the business of the request answers, and whoever implements a {@code Price<Order>} cannot take a text. */
    @Test
    public void testTheTypeArgumentIsNotPartOfTheExtensionPoint() {
        runner.withUserConfiguration(OtherType.class).run(spring -> {
            Price<String> price = spring.getBean(OtherType.class).price;
            @SuppressWarnings("unchecked") ExtensionContext<String> context = spring.getBean(ExtensionContext.class);
            assertEquals("default price", context.callWith("fresh", () -> price.price("text")));
            ClassCastException e = assertThrows(ClassCastException.class, () -> context.callWith("retail", () -> price.price("text")));
            assertTrue(e.getMessage().startsWith("class java.lang.String cannot be cast to class " + Order.class.getName()), e.getMessage());
        });
    }

    /** Every way to ask for all of them, and for a certain one. */
    static class BeanConsumer {
        final Map<String, Collection<Price<Order>>> injected = new LinkedHashMap<>();
        private final Price<Order> qualified;

        BeanConsumer(Map<String, Price<Order>> map, Optional<List<Price<Order>>> optional, ObjectProvider<List<Price<Order>>> provider,
                     ObjectProvider<Price<Order>> stream, @Qualifier("genericConfig.RetailBusiness") Price<Order> qualified) {
            injected.put("map", map.values());
            injected.put("optional", optional.orElseThrow());
            injected.put("provider", provider.getObject());
            injected.put("stream", stream.stream().toList());
            injected.put("ordered stream", stream.orderedStream().toList());
            this.qualified = qualified;
        }
    }

    /** An implementation that builds on another one. */
    static class RoundedPrice implements Price<Order> {
        final Price<Order> other;
        @ExtensionInject
        Price<Order> annotated;

        @Autowired
        RoundedPrice(ObjectProvider<Price<Order>> other) {
            this(other.getObject());
        }

        RoundedPrice(Price<Order> other) {
            this.other = other;
        }

        @Override
        public String price(Order order) {
            return "rounded " + other.price(order);
        }
    }

    @Configuration
    static class RoundedByMethod {
        @Bean
        RoundedPrice rounded(Optional<Price<Order>> retail) {
            return new RoundedPrice(retail.orElseThrow());
        }
    }

    /** As before. The proxy may lead back to the implementation itself, which would call itself without end. */
    @Test
    public void testAnImplementationStillGetsTheBeanItBuildsOn() {
        for (Class<?> declaration : List.of(RoundedPrice.class, RoundedByMethod.class)) {
            runner.withUserConfiguration(declaration).run(spring -> {
                assertNull(spring.getStartupFailure(), declaration.getSimpleName());
                RoundedPrice rounded = spring.getBean(RoundedPrice.class);
                assertSame(spring.getBean(RetailBusiness.class), rounded.other);
                assertEquals("default price", price(spring, "fresh", rounded.annotated));
            });
        }
    }

    /** What is asked for is only known from the subclass. */
    static class Holder<T> {
        T value;

        @Autowired
        void setValue(T value) {
            this.value = value;
        }
    }

    static class HolderOfOne extends Holder<Price<Order>> {
    }

    static class HolderOfAList extends Holder<List<Price<Order>>> {
    }

    static class HolderOfAMap extends Holder<Map<String, Price<Order>>> {
    }

    static class HolderOfAnArray extends Holder<Price<Order>[]> {
    }

    static class HolderOfAProvider extends Holder<ObjectProvider<Price<Order>>> {
    }

    @Test
    public void testWhatAGenericSuperclassAsksForIsSeenAsWell() {
        runner.withUserConfiguration(HolderOfOne.class, HolderOfAList.class, HolderOfAMap.class, HolderOfAnArray.class, HolderOfAProvider.class).run(spring -> {
            assertNull(spring.getStartupFailure());
            assertEquals("default price", price(spring, "fresh", spring.getBean(HolderOfOne.class).value));
            assertEquals("default price", price(spring, "fresh", spring.getBean(HolderOfAProvider.class).value.getObject()));
            List<Price<Order>> beans = List.of(spring.getBean(RetailBusiness.class));
            assertEquals(beans, spring.getBean(HolderOfAList.class).value);
            assertEquals(beans, List.copyOf(spring.getBean(HolderOfAMap.class).value.values()));
            assertEquals(beans, List.of(spring.getBean(HolderOfAnArray.class).value));
            assertEquals(beans, spring.getBean(HolderOfAProvider.class).value.stream().toList());
        });
    }

    /** As before: these ask the container for its beans. The proxy would answer a second time for one of them. */
    @Test
    public void testCollectionsAndQualifiersStillGetTheBeansThemselves() {
        runner.withUserConfiguration(BeanConsumer.class).run(spring -> {
            assertNull(spring.getStartupFailure());
            BeanConsumer consumer = spring.getBean(BeanConsumer.class);
            RetailBusiness retail = spring.getBean(RetailBusiness.class);
            consumer.injected.forEach((how, beans) -> assertEquals(List.of(retail), List.copyOf(beans), how));
            assertSame(retail, consumer.qualified);
        });
    }
}
