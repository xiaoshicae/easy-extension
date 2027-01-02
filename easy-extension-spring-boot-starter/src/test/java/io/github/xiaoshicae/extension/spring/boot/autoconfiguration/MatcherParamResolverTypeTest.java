package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.EasyExtensionWebAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import io.github.xiaoshicae.extension.spring.boot.interfacefixture.InterfaceParamConfig;
import io.github.xiaoshicae.extension.spring.boot.matcherfixture.explicit.ExplicitTypeConfig;
import io.github.xiaoshicae.extension.spring.boot.matcherfixture.explicit.ExplicitTypeConfig.OrderParam;
import io.github.xiaoshicae.extension.spring.boot.matcherfixture.explicit.ExplicitTypeConfig.Point;
import io.github.xiaoshicae.extension.spring.boot.matcherfixture.sibling.SiblingConfig;
import io.github.xiaoshicae.extension.spring.boot.matcherfixture.sibling.SiblingConfig.Channel;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.assertj.AssertableWebApplicationContext;
import org.springframework.boot.test.context.runner.ContextConsumer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A {@code MatcherParamResolver} that returns something a business cannot match on is reported at startup, before every
 * request fails. The businesses of {@link MinimalConfig} match on a String.
 */
@SuppressWarnings("unchecked")
public class MatcherParamResolverTypeTest {
    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class, EasyExtensionWebAutoConfiguration.class));
    private final WebApplicationContextRunner runner = webRunner.withUserConfiguration(MinimalConfig.class);

    /** What {@code spring.main.lazy-initialization=true} makes of an application. */
    private WebApplicationContextRunner lazy() {
        return runner.withInitializer(context -> context.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor()));
    }

    @Configuration
    static class LambdaOfLong {
        @Bean
        MatcherParamResolver<Long> resolver() {
            return request -> 1L;
        }
    }

    abstract static class HeaderResolver<P> implements MatcherParamResolver<P> {
    }

    static class LongHeaderResolver extends HeaderResolver<Long> {
        @Override
        public Long resolve(HttpServletRequest request) {
            return 1L;
        }
    }

    @Configuration
    static class ClassOfLong {
        @Bean
        LongHeaderResolver resolver() {
            return new LongHeaderResolver();
        }
    }

    @Configuration
    static class LambdaOfList {
        @Bean
        MatcherParamResolver<List<String>> resolver() {
            return request -> List.of("biz.retail");
        }
    }

    private static List<String> warnings(WebApplicationContextRunner runner, ContextConsumer<AssertableWebApplicationContext> consumer) {
        Logger logger = (Logger) LoggerFactory.getLogger(MatcherParamResolver.class.getPackageName());
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            runner.run(context -> {
                assertNull(context.getStartupFailure());
                consumer.accept(context);
            });
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Test
    public void testATypeABusinessCannotMatchOnIsReported() {
        for (Class<?> resolver : List.of(LambdaOfLong.class, ClassOfLong.class, LongHeaderResolver.class, LambdaOfList.class)) {
            for (WebApplicationContextRunner runner : List.of(runner, lazy())) {
                List<String> warnings = warnings(runner.withUserConfiguration(resolver), context -> { });
                assertEquals(1, warnings.size(), resolver.getSimpleName() + warnings);
                String returned = resolver == LambdaOfList.class ? "java.util.List" : "java.lang.Long";
                assertTrue(warnings.get(0).contains("the MatcherParamResolver bean returns [" + returned + "], but business ["
                        + MinimalConfig.class.getName() + "$"), warnings.get(0));
                assertTrue(warnings.get(0).contains("] matches on [java.lang.String], which fails with a ClassCastException. Use the same type for both"),
                        warnings.get(0));
            }
        }
    }

    @Configuration
    static class LambdaOfString {
        @Bean
        MatcherParamResolver<String> resolver() {
            return request -> "biz.retail";
        }
    }

    @Configuration
    static class LambdaOfObject {
        @Bean
        MatcherParamResolver<Object> resolver() {
            return request -> "biz.retail";
        }
    }

    @Configuration
    static class LambdaOfAnInterfaceOfString {
        @Bean
        MatcherParamResolver<CharSequence> resolver() {
            return request -> "biz.retail";
        }
    }

    @Configuration
    static class UnknownType {
        @Bean
        MatcherParamResolver<?> resolver() {
            return request -> "biz.retail";
        }
    }

    @Configuration
    static class RawType {
        @Bean
        @SuppressWarnings("rawtypes")
        MatcherParamResolver resolver() {
            return request -> "biz.retail";
        }
    }

    /** Odd, but it says nothing certain: the resolver behind it returns an Object, which may be a String. */
    @Configuration
    static class LowerBoundOnly {
        @Bean
        MatcherParamResolver<? super Long> resolver() {
            MatcherParamResolver<Object> resolver = request -> "biz.retail";
            return resolver;
        }
    }

    /** "No request has an identity": null fits every type. */
    @Configuration
    static class NothingButNull {
        @Bean
        MatcherParamResolver<Void> resolver() {
            return request -> null;
        }
    }

    @Configuration
    static class PrimaryOfTwo {
        @Bean
        @Primary
        MatcherParamResolver<String> resolver() {
            return request -> "biz.retail";
        }

        @Bean
        MatcherParamResolver<Long> notUsed() {
            return request -> 1L;
        }
    }

    @Test
    public void testATypeThatMayFitIsNotReported() {
        for (Class<?> resolver : List.of(LambdaOfString.class, LambdaOfObject.class, LambdaOfAnInterfaceOfString.class, UnknownType.class,
                RawType.class, LowerBoundOnly.class, NothingButNull.class, PrimaryOfTwo.class)) {
            assertEquals(List.of(), warnings(runner.withUserConfiguration(resolver), context -> { }), resolver.getSimpleName());
        }
    }

    static class Order {
    }

    record FinalOrder() {
    }

    @Configuration
    static class OrderMayBeSubclassed {
        @Bean
        MatcherParamResolver<Order> resolver() {
            return request -> new Order();
        }
    }

    @Configuration
    static class OrderIsFinal {
        @Bean
        MatcherParamResolver<FinalOrder> resolver() {
            return request -> new FinalOrder();
        }
    }

    @Test
    public void testABusinessMayMatchOnAnInterface() {
        WebApplicationContextRunner tenants = webRunner.withUserConfiguration(InterfaceParamConfig.class);
        // what the resolver returns may be a subclass of Order that implements the interface
        assertEquals(List.of(), warnings(tenants.withUserConfiguration(OrderMayBeSubclassed.class), context -> { }));
        assertEquals(1, warnings(tenants.withUserConfiguration(OrderIsFinal.class), context -> { }).size());
    }

    private static String answer(AssertableWebApplicationContext spring, Function<ExtensionContext<Object>, String> point) {
        ExtensionContext<Object> context = spring.getBean(ExtensionContext.class);
        Object param = spring.getBean(MatcherParamResolver.class).resolve(new MockHttpServletRequest());
        return context.callWith(param, () -> point.apply(context));
    }

    /** Only a request of the business that mounts the ability would fail, the others are fine. */
    @Test
    public void testAnAbilityThatNeedsAnotherTypeIsNotReported() {
        assertEquals(List.of(), warnings(webRunner.withUserConfiguration(SiblingConfig.class), spring ->
                assertEquals("default", answer(spring, context -> context.first(Channel.class).channel()))));
    }

    @Test
    public void testAnotherTypeThanTheConfiguredOneIsNotReported() {
        assertEquals(List.of(), warnings(webRunner.withUserConfiguration(ExplicitTypeConfig.class)
                .withPropertyValues("easy-extension.matcher-param-type=" + OrderParam.class.getName()), spring ->
                assertEquals("scene", answer(spring, context -> context.first(Point.class).answer()))));
    }

    @Test
    public void testTheCheckCreatesNoLazyResolver() {
        for (Class<?> resolver : List.of(LambdaOfString.class, PrimaryOfTwo.class)) {
            lazy().withUserConfiguration(resolver).run(context -> {
                assertNull(context.getStartupFailure());
                assertFalse(context.getBeanFactory().containsSingleton("resolver"), resolver.getSimpleName());
            });
        }
    }

    @Configuration
    static class PrimaryOfTwoDoesNotFit {
        @Bean
        MatcherParamResolver<String> notUsed() {
            return request -> "biz.retail";
        }

        @Bean
        @Primary
        MatcherParamResolver<Long> resolver() {
            return request -> 1L;
        }
    }

    @Test
    public void testThePrimaryResolverIsChecked() {
        assertEquals(1, warnings(runner.withUserConfiguration(PrimaryOfTwoDoesNotFit.class), context -> { }).size());
    }
}
