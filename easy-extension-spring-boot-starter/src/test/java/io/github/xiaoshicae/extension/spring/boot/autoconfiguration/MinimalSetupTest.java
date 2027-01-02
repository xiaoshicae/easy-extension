package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.EasyExtensionWebAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * The smallest setup the README shows: the business is a code in a request header ({@code T = String}), every
 * business matches its own code, and endpoints that do not use extension points stay out of the framework.
 */
public class MinimalSetupTest {

    @RestController
    static class Endpoints {
        @ExtensionInject
        private Greeting greeting;

        @GetMapping("/hello")
        String hello() {
            return greeting.hello();
        }

        /** A plain HTTP endpoint: it never touches an extension point. */
        @GetMapping("/ping")
        String ping() {
            return "pong";
        }
    }

    @RestControllerAdvice
    static class Errors {
        @ExceptionHandler(ResolutionException.class)
        ResponseEntity<String> handle(ResolutionException e) {
            return ResponseEntity.status(422).body(e.reason().name());
        }
    }

    /** What the user writes: the resolver bean is all it takes (plus a match per business, see MinimalConfig). */
    @Configuration
    @EnableWebMvc
    static class Minimal {
        @Bean
        MatcherParamResolver<String> resolver() {
            return request -> request.getHeader("X-Biz-Code");
        }

        @Bean
        Endpoints endpoints() {
            return new Endpoints();
        }

        @Bean
        Errors errors() {
            return new Errors();
        }
    }

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class, EasyExtensionWebAutoConfiguration.class))
            .withUserConfiguration(MinimalConfig.class, Minimal.class);

    private static MockMvc mvc(org.springframework.context.ApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup((WebApplicationContext) context).build();
    }

    private static String answer(MockMvc mvc, MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request).andReturn().getResponse();
        return response.getStatus() + " " + response.getContentAsString();
    }

    @Test
    public void testTheBusinessCodeInTheHeaderPicksTheImplementation() {
        runner.run(ctx -> {
            MockMvc mvc = mvc(ctx);

            assertEquals("200 hello from retail", answer(mvc, get("/hello").header("X-Biz-Code", "biz.retail")));
            assertEquals("200 hello from fresh", answer(mvc, get("/hello").header("X-Biz-Code", "biz.fresh")));
        });
    }

    @Test
    public void testNoCodeOrAnUnknownCodeIsAnErrorInStrictMode() {
        runner.run(ctx -> {
            MockMvc mvc = mvc(ctx);

            assertEquals("422 NO_BUSINESS_MATCHED", answer(mvc, get("/hello")));
            assertEquals("422 NO_BUSINESS_MATCHED", answer(mvc, get("/hello").header("X-Biz-Code", "biz.other")));
        });
    }

    @Test
    public void testUnknownBusinessesFallBackToTheDefaultsWhenAllowed() {
        runner.withPropertyValues("easy-extension.allow-unknown-business=true").run(ctx -> {
            MockMvc mvc = mvc(ctx);

            assertEquals("200 hello from retail", answer(mvc, get("/hello").header("X-Biz-Code", "biz.retail")));
            assertEquals("200 hello from default", answer(mvc, get("/hello")));
            assertEquals("200 hello from default", answer(mvc, get("/hello").header("X-Biz-Code", "biz.other")));
        });
    }

    @Test
    public void testAnEndpointInsideTheBoundPathsNeedsAnIdentityEvenIfItIgnoresExtensionPoints() {
        runner.run(ctx -> assertEquals("422 NO_BUSINESS_MATCHED", answer(mvc(ctx), get("/ping"))));
    }

    @Test
    public void testTheErrorSaysHowToExcludeAnEndpointThatNeedsNoBusiness() {
        runner.run(ctx -> {
            String message = mvc(ctx).perform(get("/shop/ping").contextPath("/shop")).andReturn().getResolvedException().getMessage();
            assertTrue(message.startsWith("no business matched: the matcher param is null, "), message);
            assertTrue(message.endsWith("; if GET /ping needs no business, exclude its path instead, "
                    + "e.g. with easy-extension.session-exclude-path-patterns"), message);
        });
        // the path of the message, as it is: the property does not know the context path
        runner.withPropertyValues("easy-extension.session-exclude-path-patterns=/ping").run(ctx ->
                assertEquals("200 pong", answer(mvc(ctx), get("/shop/ping").contextPath("/shop"))));
    }

    /** E.g. the fallback of a single-page application: its pattern also matches the other endpoints. */
    @RestController
    static class Fallback {
        @GetMapping("/{page}")
        String page(@PathVariable("page") String page) {
            return "page " + page;
        }
    }

    @Test
    public void testFollowingTheHintForAFallbackKeepsTheOtherEndpointsBound() {
        WebApplicationContextRunner withFallback = runner.withUserConfiguration(Fallback.class);
        withFallback.run(ctx -> {
            String message = mvc(ctx).perform(get("/about")).andReturn().getResolvedException().getMessage();
            assertTrue(message.contains("; if GET /about needs no business, "), message);
        });
        withFallback.withPropertyValues("easy-extension.session-exclude-path-patterns=/about").run(ctx -> {
            MockMvc mvc = mvc(ctx);

            assertEquals("200 page about", answer(mvc, get("/about")));
            assertEquals("200 hello from retail", answer(mvc, get("/hello").header("X-Biz-Code", "biz.retail")));
        });
    }

    @Test
    public void testPlainEndpointsStayOutOfTheFrameworkWhenExcluded() {
        runner.withPropertyValues("easy-extension.session-exclude-path-patterns=/ping").run(ctx -> {
            MockMvc mvc = mvc(ctx);

            assertEquals("200 pong", answer(mvc, get("/ping")));
            assertEquals("422 NO_BUSINESS_MATCHED", answer(mvc, get("/hello")));
            assertEquals("200 hello from retail", answer(mvc, get("/hello").header("X-Biz-Code", "biz.retail")));
        });
    }

    @Test
    public void testOnlyTheIncludedPathsAreBound() {
        runner.withPropertyValues("easy-extension.session-include-path-patterns=/hello").run(ctx -> {
            MockMvc mvc = mvc(ctx);

            assertEquals("200 pong", answer(mvc, get("/ping")));
            assertEquals("200 hello from fresh", answer(mvc, get("/hello").header("X-Biz-Code", "biz.fresh")));
        });
    }
}
