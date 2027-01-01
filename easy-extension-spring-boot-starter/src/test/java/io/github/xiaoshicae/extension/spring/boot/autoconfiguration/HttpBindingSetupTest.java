package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionConfigurationProperties;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.EasyExtensionWebAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.ExtensionSessionInterceptor;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import io.github.xiaoshicae.extension.spring.boot.libraryfixture.LibraryAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurationSupport;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** What it takes for HTTP requests to be bound, in applications that are set up in different ways. */
public class HttpBindingSetupTest {
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class, EasyExtensionWebAutoConfiguration.class,
                    LibraryAutoConfiguration.class))
            .withUserConfiguration(MinimalConfig.class, Endpoints.class);

    @RestController
    static class Endpoints {
        @ExtensionInject
        private Greeting greeting;

        @GetMapping("/hello")
        String hello() {
            return greeting.hello();
        }

        @GetMapping("/open/status")
        String status() {
            return "up";
        }
    }

    @Configuration
    @EnableWebMvc
    static class Mvc {
    }

    private static String answer(ApplicationContext context, MockHttpServletRequestBuilder request) throws Exception {
        return MockMvcBuilders.webAppContextSetup((WebApplicationContext) context).build().perform(request).andReturn().getResponse().getContentAsString();
    }

    @Test
    public void testTheResolverMayComeFromAnyAutoConfiguration() {
        runner.withUserConfiguration(Mvc.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals("hello from retail", answer(context, get("/hello").header("X-Biz-Code", "biz.retail")));
        });
    }

    @Test
    public void testPathPatternsMayOmitTheLeadingSlash() {
        for (String property : List.of("exclude-path-patterns=open/**", "exclude-path-patterns=/missing,**/status", "include-path-patterns=hello")) {
            runner.withUserConfiguration(Mvc.class).withPropertyValues("easy-extension.session-" + property).run(context -> {
                assertNull(context.getStartupFailure(), property);
                assertEquals("up", answer(context, get("/open/status")), property);
                assertEquals("hello from retail", answer(context, get("/hello").header("X-Biz-Code", "biz.retail")), property);
            });
        }
    }

    /** Every spelling that Spring Boot binds to a boolean means the same to the filter. */
    @Test
    public void testTheCleanupFilterFollowsItsProperty() {
        for (String value : List.of("true", "on", "yes", "1", "false", "off", "no", "0")) {
            runner.withPropertyValues("easy-extension.enable-session-auto-cleanup=" + value).run(context -> {
                boolean bound = context.getBean(EasyExtensionConfigurationProperties.class).isEnableSessionAutoCleanup();
                assertEquals(List.of("true", "on", "yes", "1").contains(value), bound, value);
                assertEquals(bound, context.containsBean("sessionCleanupFilterRegistration"), value);
            });
        }
        runner.run(context -> assertTrue(context.containsBean("sessionCleanupFilterRegistration")));
    }

    /** Spring Boot explains this exception with the property, its value and where that comes from. */
    @Test
    public void testAnInvalidSwitchOfTheCleanupFilterIsExplained() {
        runner.withPropertyValues("easy-extension.enable-session-auto-cleanup=maybe").run(context -> {
            Throwable failure = context.getStartupFailure();
            while (failure != null && !(failure instanceof BindException)) {
                failure = failure.getCause();
            }
            assertEquals("easy-extension.enable-session-auto-cleanup", assertInstanceOf(BindException.class, failure).getName().toString());
        });
    }

    @Configuration
    static class OwnMvc extends WebMvcConfigurationSupport {
    }

    @Configuration
    static class OwnMvcThatBinds extends WebMvcConfigurationSupport {
        @Autowired
        private ExtensionContext<String> context;
        @Autowired
        private MatcherParamResolver<String> resolver;

        @Bean
        ExtensionSessionInterceptor<String> sessionInterceptor() {
            return new ExtensionSessionInterceptor<>(context, resolver);
        }

        @Override
        protected void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(sessionInterceptor());
        }
    }

    /** With such a class Spring MVC asks no {@code WebMvcConfigurer}, and that is how the interceptor is registered. */
    @Test
    public void testAnApplicationThatReplacesTheMvcConfigurationIsTold() {
        assertEquals(List.of("[Easy Extension] HTTP requests are not bound to a business by the starter: [" + OwnMvc.class.getName()
                + "] extends WebMvcConfigurationSupport, and then Spring MVC ignores all WebMvcConfigurer beans, including the one that "
                + "registers the ExtensionSessionInterceptor. Implement WebMvcConfigurer instead, or register an ExtensionSessionInterceptor in "
                + "addInterceptors of that class; declare it as a bean to end this warning"), warningsOf(OwnMvc.class));
        assertEquals(List.of(), warningsOf(Mvc.class));
        // as the message says
        assertEquals(List.of(), warningsOf(OwnMvcThatBinds.class));
        runner.withUserConfiguration(OwnMvcThatBinds.class).run(context ->
                assertEquals("hello from retail", answer(context, get("/hello").header("X-Biz-Code", "biz.retail"))));
    }

    private List<String> warningsOf(Class<?> mvc) {
        Logger logger = (Logger) LoggerFactory.getLogger(MatcherParamResolver.class.getPackageName());
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            runner.withUserConfiguration(mvc).run(context -> assertNull(context.getStartupFailure()));
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
    }
}
