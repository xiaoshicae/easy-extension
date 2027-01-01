package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.genericfixture.GenericConfig;
import io.github.xiaoshicae.extension.spring.boot.genericfixture.GenericConfig.*;
import jakarta.annotation.Resource;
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
        @Autowired
        private Price<Order> plainField;
        @ExtensionInject
        private Price<Order> annotatedField;
        @Resource
        private Price<Order> resource;

        Consumer(Price<Order> plain, Optional<Price<Order>> optional, ObjectProvider<Price<Order>> provider, @ExtensionInject Price<Order> annotated,
                 @ExtensionInject Optional<Price<Order>> annotatedOptional, @ExtensionInject ObjectProvider<Price<Order>> annotatedProvider) {
            injected.put("plain", plain);
            injected.put("optional", optional.orElseThrow());
            injected.put("provider", provider.getObject());
            injected.put("unique", provider.getIfUnique());
            injected.put("annotated", annotated);
            injected.put("annotated optional", annotatedOptional.orElseThrow());
            injected.put("annotated provider", annotatedProvider.getObject());
        }

        Map<String, Price<Order>> all() {
            injected.put("plain field", plainField);
            injected.put("annotated field", annotatedField);
            injected.put("resource", resource);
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

    /** Every way to ask for all of them, and for a certain one. */
    static class BeanConsumer {
        final Map<String, Collection<Price<Order>>> injected = new LinkedHashMap<>();
        private final Price<Order> qualified;
        @Autowired
        private List<Price<Order>> field;

        BeanConsumer(List<Price<Order>> list, Map<String, Price<Order>> map, Price<Order>[] array, Optional<List<Price<Order>>> optional,
                     ObjectProvider<List<Price<Order>>> provider, ObjectProvider<Price<Order>> stream,
                     @Qualifier("genericConfig.RetailBusiness") Price<Order> qualified) {
            injected.put("list", list);
            injected.put("map", map.values());
            injected.put("array", List.of(array));
            injected.put("optional", optional.orElseThrow());
            injected.put("provider", provider.getObject());
            injected.put("stream", stream.stream().toList());
            injected.put("ordered stream", stream.orderedStream().toList());
            this.qualified = qualified;
        }

        Map<String, Collection<Price<Order>>> all() {
            injected.put("field", field);
            return injected;
        }
    }

    /** An implementation that builds on another one. */
    static class RoundedPrice implements Price<Order> {
        final Price<Order> constructor;
        @Autowired
        Price<Order> field;
        @ExtensionInject
        Price<Order> annotated;

        RoundedPrice(Price<Order> constructor) {
            this.constructor = constructor;
        }

        @Override
        public String price(Order order) {
            return "rounded " + constructor.price(order);
        }
    }

    @Configuration
    static class RoundedByMethod {
        @Bean
        RoundedPrice rounded(Price<Order> retail) {
            return new RoundedPrice(retail);
        }
    }

    /** As before. The proxy may lead back to the implementation itself, which would call itself without end. */
    @Test
    public void testAnImplementationStillGetsTheBeanItBuildsOn() {
        for (Class<?> declaration : List.of(RoundedPrice.class, RoundedByMethod.class)) {
            runner.withUserConfiguration(declaration).run(spring -> {
                assertNull(spring.getStartupFailure(), declaration.getSimpleName());
                RoundedPrice rounded = spring.getBean(RoundedPrice.class);
                assertSame(spring.getBean(RetailBusiness.class), rounded.constructor);
                assertSame(spring.getBean(RetailBusiness.class), rounded.field);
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
            consumer.all().forEach((how, beans) -> assertEquals(List.of(retail), List.copyOf(beans), how));
            assertSame(retail, consumer.qualified);
        });
    }
}
