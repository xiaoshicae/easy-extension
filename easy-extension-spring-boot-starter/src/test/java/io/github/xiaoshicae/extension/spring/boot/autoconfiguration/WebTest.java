package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.Binding;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.EasyExtensionWebAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.ExtensionSessionInterceptor;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.SessionCleanupFilter;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.*;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.DomainConfig;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.ParameterizableViewController;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.util.UrlPathHelper;

import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings({"unchecked", "rawtypes"})
public class WebTest {

    // ---- the interceptor

    private final ExtensionContext<Param> context = ExtensionContext.<Param>builder()
            .extensionPoint(Pay.class, Ship.class)
            .defaultImplementation(new DefaultPay()).defaultImplementation(new DefaultShip())
            .ability(new FastShipAbility()).business(new RetailBusiness()).strict(false).build();
    private final ExtensionContext<Param> strict = ExtensionContext.<Param>builder()
            .extensionPoint(Pay.class, Ship.class)
            .defaultImplementation(new DefaultPay()).defaultImplementation(new DefaultShip())
            .ability(new FastShipAbility()).business(new RetailBusiness()).build();
    private final MatcherParamResolver<Param> resolver = request -> new Param(request.getHeader("X-Tenant"));
    private final ExtensionSessionInterceptor<Param> interceptor = new ExtensionSessionInterceptor<>(context, resolver);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private static MockHttpServletRequest request(String tenant) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant", tenant);
        return request;
    }

    private void assertNothingBound() {
        assertEquals(ResolutionException.Reason.NO_BINDING, assertThrows(ResolutionException.class, context::current).reason());
    }

    @Test
    public void testTheRequestIsBoundWhileItIsHandled() throws Exception {
        MockHttpServletRequest request = request("retail");

        assertTrue(interceptor.preHandle(request, response, new Object()));
        assertEquals("retail-pay", context.first(Pay.class).pay());
        assertEquals("fast-ship", context.first(Ship.class).ship());

        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();
    }

    @Test
    public void testAnAsyncDispatchIsBoundToWhatTheRequestWasResolvedTo() {
        MockHttpServletRequest request = request("retail");

        interceptor.preHandle(request, response, new Object());
        // the handler returned a DeferredResult: the work continues on another thread, this one must be clean
        interceptor.afterConcurrentHandlingStarted(request, response, new Object());
        assertNothingBound();

        // the async dispatch comes back through the interceptor, when the resolver may not find the tenant any more
        request.removeHeader("X-Tenant");
        request.setDispatcherType(DispatcherType.ASYNC);
        interceptor.preHandle(request, response, new Object());
        assertEquals("retail-pay", context.first(Pay.class).pay());
        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();

        // only for that dispatch: the next one is resolved
        interceptor.preHandle(request, response, new Object());
        assertEquals("default-pay", context.first(Pay.class).pay());
        interceptor.afterCompletion(request, response, new Object(), null);
    }

    /** {@code AsyncContext.dispatch} called by the application itself: Spring MVC did not announce it. */
    @Test
    public void testAnAsyncDispatchThatSpringDidNotStartIsResolved() {
        MockHttpServletRequest request = request("retail");
        request.setDispatcherType(DispatcherType.ASYNC);

        interceptor.preHandle(request, response, new Object());
        assertEquals("retail-pay", context.first(Pay.class).pay());
        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();
    }

    @Test
    public void testSeveralInterceptorsKeepTheirResolutionsApart() {
        ExtensionSessionInterceptor<Param> inner = new ExtensionSessionInterceptor<>(context, request -> new Param("nobody"));
        MockHttpServletRequest request = request("retail");
        interceptor.preHandle(request, response, new Object());
        inner.preHandle(request, response, new Object());
        inner.afterConcurrentHandlingStarted(request, response, new Object());
        interceptor.afterConcurrentHandlingStarted(request, response, new Object());

        request.setDispatcherType(DispatcherType.ASYNC);
        interceptor.preHandle(request, response, new Object());
        assertEquals("retail-pay", context.first(Pay.class).pay());
        inner.preHandle(request, response, new Object());
        assertEquals("default-pay", context.first(Pay.class).pay());
        inner.afterCompletion(request, response, new Object(), null);
        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();
    }

    @Test
    public void testNestedDispatchesOfOneRequestUnwindInOrder() throws Exception {
        MockHttpServletRequest request = request("retail");

        interceptor.preHandle(request, response, new Object());
        request.removeHeader("X-Tenant");
        request.addHeader("X-Tenant", "nobody");
        interceptor.preHandle(request, response, new Object());                  // e.g. a forward
        assertEquals("default-pay", context.first(Pay.class).pay());

        interceptor.afterCompletion(request, response, new Object(), null);
        assertEquals("retail-pay", context.first(Pay.class).pay());
        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();
    }

    @Test
    public void testAResolverFailureBindsNothing() {
        ExtensionSessionInterceptor<Param> failing = new ExtensionSessionInterceptor<>(context, request -> {
            throw new IllegalArgumentException("no tenant header");
        });
        assertThrows(IllegalArgumentException.class, () -> failing.preHandle(request("x"), response, new Object()));
        assertNothingBound();
    }

    @Test
    public void testTheErrorPageIsNeverBound() {
        ExtensionSessionInterceptor<Param> interceptor = new ExtensionSessionInterceptor<>(strict, resolver);
        MockHttpServletRequest dispatched = request("nobody");
        dispatched.setDispatcherType(DispatcherType.ERROR);
        MockHttpServletRequest forwarded = request("nobody");           // by the filter of Spring Boot, in a WAR
        forwarded.setDispatcherType(DispatcherType.FORWARD);
        forwarded.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 400);

        for (MockHttpServletRequest error : List.of(dispatched, forwarded)) {
            // no business matches "nobody": the request itself fails, but rendering /error must not fail again
            assertTrue(interceptor.preHandle(error, response, new Object()));
            assertFalse(strict.isBound());
            interceptor.afterCompletion(error, response, new Object(), null);
        }
    }

    /** E.g. a controller that forwards to {@code /error} itself. */
    @Test
    public void testAnErrorPageInsideABoundRequestLeavesItsBindingAlone() {
        MockHttpServletRequest request = request("retail");
        interceptor.preHandle(request, response, new Object());

        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
        interceptor.preHandle(request, response, new Object());
        interceptor.afterCompletion(request, response, new Object(), null);
        assertEquals("retail-pay", context.first(Pay.class).pay(), "completing the error page must not end the outer binding");

        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();
    }

    /** E.g. an exception handler that returns {@code "forward:/help"}. Spring MVC sets the status to 200 then. */
    @Test
    public void testAForwardAfterAHandledExceptionIsNoErrorPage() {
        MockHttpServletRequest request = request("retail");
        request.setDispatcherType(DispatcherType.FORWARD);
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 200);

        interceptor.preHandle(request, response, new Object());
        assertEquals("retail-pay", context.first(Pay.class).pay());
        // resolving the next exception may set an error status: what was bound must be closed all the same
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 409);
        interceptor.afterCompletion(request, response, new Object(), null);
        assertNothingBound();
    }

    @Test
    public void testAStaticResourceInsideABoundRequestLeavesItsBindingAlone() {
        ExtensionSessionInterceptor<Param> interceptor = new ExtensionSessionInterceptor<>(strict,
                request -> new Param(request.getDispatcherType() == DispatcherType.INCLUDE ? null : request.getHeader("X-Tenant")));
        MockHttpServletRequest request = request("retail");
        Object resources = new ResourceHttpRequestHandler();

        interceptor.preHandle(request, response, new Object());
        request.setDispatcherType(DispatcherType.INCLUDE);
        assertTrue(interceptor.preHandle(request, response, resources));
        assertEquals("retail-pay", strict.first(Pay.class).pay());
        interceptor.afterCompletion(request, response, resources, null);
        request.setDispatcherType(DispatcherType.REQUEST);

        assertEquals("retail-pay", strict.first(Pay.class).pay(), "completing the include must not end the outer binding");
        interceptor.afterCompletion(request, response, new Object(), null);
        assertFalse(strict.isBound());
    }

    private static ParameterizableViewController viewController(String viewName) {
        ParameterizableViewController controller = new ParameterizableViewController();
        controller.setViewName(viewName);
        return controller;
    }

    @Test
    public void testOnlyHandlersWithoutCodeOfTheApplicationNeedNoBusiness() {
        ExtensionSessionInterceptor<Param> interceptor = new ExtensionSessionInterceptor<>(strict, resolver);
        ParameterizableViewController redirect = new ParameterizableViewController();
        redirect.setView(new RedirectView("/index.html"));
        for (Object handler : List.of(new ResourceHttpRequestHandler(), viewController("forward:/index.html"),
                viewController("redirect:/index.html"), redirect)) {
            MockHttpServletRequest request = request("nobody");
            assertTrue(interceptor.preHandle(request, response, handler), handler.toString());
            assertFalse(strict.isBound());
            interceptor.afterCompletion(request, response, handler, null);
        }
        // a template may use extension points
        for (Object handler : List.of(new Object(), viewController("page"), new ParameterizableViewController())) {
            assertEquals(ResolutionException.Reason.NO_BUSINESS_MATCHED, assertThrows(ResolutionException.class,
                    () -> interceptor.preHandle(request("nobody"), response, handler), handler.toString()).reason());
        }
    }

    @Test
    public void testOutsideSpringMvcTheHintNamesTheAddress() {
        // Spring MVC parses the path before it asks the interceptors, see MinimalSetupTest
        ResolutionException e = assertThrows(ResolutionException.class, () -> new ExtensionSessionInterceptor<>(strict, resolver)
                .preHandle(new MockHttpServletRequest("POST", "/login"), response, new Object()));
        assertEquals(ResolutionException.Reason.NO_BUSINESS_MATCHED, e.reason());
        assertTrue(e.getMessage().endsWith("; if POST /login needs no business, exclude its path instead, "
                + "e.g. with easy-extension.session-exclude-path-patterns"), e.getMessage());
    }

    @Test
    public void testTheHintTakesThePlaceOfTheOriginalErrorAndKeepsItsOrigin() {
        ExtensionContext<Param> refusing = ExtensionContext.<Param>builder().extensionPoint(Pay.class).defaultImplementation(new DefaultPay())
                .business(BusinessDefinition.of("biz.a", param -> {
                    throw new ResolutionException(ResolutionException.Reason.NO_BUSINESS_MATCHED, "the tenant is closed");
                }, new Object())).build();
        ResolutionException e = assertThrows(ResolutionException.class,
                () -> new ExtensionSessionInterceptor<>(refusing, resolver).preHandle(request("x"), response, new Object()));

        assertTrue(e.getMessage().startsWith("the tenant is closed; if "), e.getMessage());
        // Tomcat prints the root cause only, which would not have the hint
        assertNull(e.getCause());
        assertEquals(WebTest.class.getName(), e.getStackTrace()[0].getClassName());
    }

    /** With the older way to match paths it is the decoded one, and a log must not get lines that a client made up. */
    @Test
    public void testThePathInTheErrorStaysOnItsLine() {
        MockHttpServletRequest request = request("nobody");
        request.setAttribute(UrlPathHelper.PATH_ATTRIBUTE, "/订单/1\r\nFORGED\u0085\u2028LINE");
        String message = assertThrows(ResolutionException.class,
                () -> new ExtensionSessionInterceptor<>(strict, resolver).preHandle(request, response, new Object())).getMessage();
        assertTrue(message.contains("/订单/1??FORGED??LINE needs no business"), message);
    }

    /** E.g. of a context that the application has wrapped, with a handler for just this error. */
    private static final class NoTenant extends ResolutionException {
        NoTenant() {
            super(Reason.NO_BUSINESS_MATCHED, "no tenant");
        }
    }

    private ResolutionException thrownFor(ResolutionException failure) {
        ExtensionContext<Param> wrapped = (ExtensionContext<Param>) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ExtensionContext.class}, (proxy, method, args) -> {
                    throw failure;
                });
        return assertThrows(ResolutionException.class, () -> new ExtensionSessionInterceptor<>(wrapped, resolver).preHandle(request("x"), response, new Object()));
    }

    @Test
    public void testAnErrorOfTheApplicationIsNotReplaced() {
        NoTenant own = new NoTenant();
        assertSame(own, thrownFor(own));

        ResolutionException caused = new ResolutionException(ResolutionException.Reason.NO_BUSINESS_MATCHED, "no business matched");
        caused.initCause(own);
        assertSame(own, thrownFor(caused).getCause());
    }

    @Test
    public void testOtherFailuresAreErrorsForStaticResourcesToo() {
        Object resources = new ResourceHttpRequestHandler();
        ExtensionSessionInterceptor<Param> refusing = new ExtensionSessionInterceptor<>(strict, request -> {
            throw new SecurityException("invalid token");
        });
        assertEquals("invalid token", assertThrows(SecurityException.class,
                () -> refusing.preHandle(request("retail"), response, resources)).getMessage());

        ExtensionContext<Param> ambiguous = ExtensionContext.<Param>builder().extensionPoint(Pay.class).defaultImplementation(new DefaultPay())
                .business(BusinessDefinition.of("biz.a", param -> true, new Object()))
                .business(BusinessDefinition.of("biz.b", param -> true, new Object())).build();
        for (Object handler : List.of(resources, new Object())) {
            ResolutionException e = assertThrows(ResolutionException.class,
                    () -> new ExtensionSessionInterceptor<>(ambiguous, resolver).preHandle(request("x"), response, handler));
            assertEquals(ResolutionException.Reason.MULTIPLE_BUSINESSES_MATCHED, e.reason());
            assertFalse(e.getMessage().contains("needs no business"), e.getMessage());
        }
        assertFalse(strict.isBound() || ambiguous.isBound());
    }

    @Test
    public void testCompletionWithoutAnyBindingIsHarmless() {
        interceptor.afterCompletion(request("retail"), response, new Object(), null);
        assertNothingBound();
    }

    // ---- the safety-net filter

    @Test
    public void testTheFilterDropsBindingsLeftOnTheThread() {
        SessionCleanupFilter filter = new SessionCleanupFilter(context);

        assertThrows(ServletException.class, () -> filter.doFilter(request("retail"), response, (req, res) -> {
            context.bind(new Param("retail"));        // never closed
            throw new ServletException("handler failed");
        }));
        assertNothingBound();
    }

    @Test
    public void testTheFilterAlsoRunsForAsyncDispatches() {
        // the work of an async request ends in a dispatch on a thread of its own
        webRunner.run(ctx -> assertEquals(EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC),
                ctx.getBean(FilterRegistrationBean.class).determineDispatcherTypes()));
    }

    // ---- auto-configuration

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class, EasyExtensionWebAutoConfiguration.class))
            .withUserConfiguration(DomainConfig.class)
            .withPropertyValues("easy-extension.allow-unknown-business=true");

    @Configuration
    static class WithResolver {
        @Bean
        MatcherParamResolver<Param> matcherParamResolver() {
            return request -> new Param(request.getHeader("X-Tenant"));
        }
    }

    @Test
    public void testASafetyNetFilterIsRegisteredByDefault() {
        webRunner.run(ctx -> {
            FilterRegistrationBean<?> filter = ctx.getBean(FilterRegistrationBean.class);
            assertEquals(Set.of("/*"), filter.getUrlPatterns());
            assertEquals(Ordered.HIGHEST_PRECEDENCE, filter.getOrder(), "around everything that may bind");
            assertEquals("easyExtensionSessionCleanupFilter", filter.getFilterName());
            assertTrue(ctx.getBeansOfType(WebMvcConfigurer.class).isEmpty(), "no interceptor without a MatcherParamResolver");
        });
        webRunner.withPropertyValues("easy-extension.enable-session-auto-cleanup=false")
                .run(ctx -> assertTrue(ctx.getBeansOfType(FilterRegistrationBean.class).isEmpty()));
    }

    @Test
    public void testAMatcherParamResolverBeanTurnsOnAutomaticBinding() {
        webRunner.withUserConfiguration(WithResolver.class).run(ctx -> {
            assertNull(ctx.getStartupFailure());
            assertEquals(1, ctx.getBeansOfType(WebMvcConfigurer.class).size());
        });
    }

    /** E.g. an application that only has servlets of its own, or Jersey. */
    @Test
    public void testSpringMvcIsOptional() {
        webRunner.withUserConfiguration(WithResolver.class).withClassLoader(new FilteredClassLoader("org.springframework.web.servlet")).run(ctx -> {
            assertNull(ctx.getStartupFailure());
            assertEquals(1, ctx.getBeansOfType(FilterRegistrationBean.class).size());
            assertFalse(ctx.containsBean("extensionSessionInterceptorConfigurer"));
        });
    }

    @Test
    public void testNothingWebIsRegisteredOutsideAServletApplication() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class, EasyExtensionWebAutoConfiguration.class))
                .withUserConfiguration(DomainConfig.class)
                .run(ctx -> {
                    assertNull(ctx.getStartupFailure());
                    assertTrue(ctx.getBeansOfType(FilterRegistrationBean.class).isEmpty());
                });
    }
}
