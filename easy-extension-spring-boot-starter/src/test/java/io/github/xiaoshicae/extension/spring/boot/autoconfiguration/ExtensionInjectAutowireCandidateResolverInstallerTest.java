package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.OrderService;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Pay;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.DomainConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.AutowireCandidateResolver;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.fixture.LazyTypeResolver;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Spring asks one resolver about everything it injects. {@code @ExtensionInject} needs its own one, and has to get along with
 * the one that is there already.
 */
public class ExtensionInjectAutowireCandidateResolverInstallerTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(DomainConfig.class)
            .withBean(Greeting.class, () -> () -> "hello");

    /** What the package says at level INFO and above while the action runs. */
    private static List<String> logged(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(EasyExtensionAutoConfiguration.class.getPackageName() + ".extension");
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            action.run();
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel().isGreaterOrEqual(Level.INFO))
                .map(event -> event.getLevel() + " " + event.getFormattedMessage()).toList();
    }

    private ApplicationContextRunner with(AutowireCandidateResolver resolver) {
        return runner.withInitializer(context ->
                ((DefaultListableBeanFactory) context.getBeanFactory()).setAutowireCandidateResolver(resolver));
    }

    static class Parameters {
        private final List<Pay> pays;
        private final OrderService service;

        Parameters(@ExtensionInject List<Pay> pays, OrderService service) {
            this.pays = pays;
            this.service = service;
        }
    }

    /** What Spring Data wants to be lazy stays lazy. */
    @Test
    public void testTheResolverOfSpringDataIsReplaced() {
        assertEquals(List.of(), logged(() -> with(new LazyTypeResolver(OrderService.class)).withUserConfiguration(Parameters.class).run(context -> {
            assertNull(context.getStartupFailure());
            Parameters parameters = context.getBean(Parameters.class);
            assertEquals("ExtensionProxyList[" + Pay.class.getName() + "]", parameters.pays.toString());
            assertTrue(AopUtils.isAopProxy(parameters.service));
        })));
        runner.withUserConfiguration(Parameters.class).run(context ->
                assertSame(context.getBean(OrderService.class), context.getBean(Parameters.class).service));
    }

    @Retention(RetentionPolicy.RUNTIME)
    @interface Region {
        String value();
    }

    static class OwnQualifier extends ContextAnnotationAutowireCandidateResolver {
        OwnQualifier() {
            addQualifierType(Region.class);
        }
    }

    record InEurope(@Region("eu") CharSequence name) {
    }

    /** Replacing it would take away what it does. */
    @Test
    public void testAnyOtherResolverIsKept() {
        assertEquals(List.of("WARN AutowireCandidateResolver " + OwnQualifier.class.getName() + " is not replaced: @ExtensionInject "
                + "on constructor/method parameters will not resolve to the session-aware extension proxies (fields are not affected)"),
                logged(() -> with(new OwnQualifier()).withUserConfiguration(InEurope.class)
                        .withBean("us", CharSequence.class, () -> "New York").withBean("eu", CharSequence.class, () -> "Paris").run(context -> {
                            assertNull(context.getStartupFailure());
                            assertEquals("Paris", context.getBean(InEurope.class).name());
                        })));
    }

    @Lazy
    static class CreatedLater {
        private final boolean complete;

        @Autowired(required = false)
        CreatedLater(Pay pay) {
            complete = true;
        }

        CreatedLater() {
            complete = false;
        }
    }

    /** Spring takes the other constructor, and the startup cannot fail any more. */
    @Test
    public void testARefusalThatNobodyPassesOnIsLogged() {
        assertEquals(List.of("ERROR [Easy Extension] constructor parameter 0 of [" + CreatedLater.class.getName() + "]: inject the extension "
                + "point [" + Pay.class.getName() + "] with @ExtensionInject. If one particular bean is meant, e.g. the one that an "
                + "implementation builds on, ask for its class or add a @Qualifier."), logged(() ->
                runner.withUserConfiguration(CreatedLater.class).run(context -> {
                    assertNull(context.getStartupFailure());
                    assertFalse(context.getBean(CreatedLater.class).complete);
                })));
    }
}
