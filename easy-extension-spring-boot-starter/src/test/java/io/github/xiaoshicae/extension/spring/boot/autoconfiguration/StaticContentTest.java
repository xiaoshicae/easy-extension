package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import io.github.xiaoshicae.extension.spring.boot.sitefixture.SiteConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.assertj.AssertableWebApplicationContext;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Requests that need no business in strict mode: static files, addresses nothing answers, and view controllers that only
 * lead somewhere else. Against a running server, because MockMvc does not follow forwards.
 */
public class StaticContentTest {
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner(AnnotationConfigServletWebServerApplicationContext::new)
            .withUserConfiguration(MinimalConfig.class, SiteConfig.class)
            // not all addresses: another program may use the same port on 127.0.0.1, and would answer the requests
            .withPropertyValues("server.address=127.0.0.1", "server.port=0", "spring.web.resources.static-locations=classpath:/site/");

    private static HttpResponse<String> send(AssertableWebApplicationContext context, String method, String path, String... headers) throws Exception {
        int port = context.getSourceApplicationContext(AnnotationConfigServletWebServerApplicationContext.class).getWebServer().getPort();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (headers.length > 0) {
            request.headers(headers);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Status and body, or the target of a redirect. */
    private static String get(AssertableWebApplicationContext context, String path, String... headers) throws Exception {
        HttpResponse<String> response = send(context, "GET", path, headers);
        String target = response.headers().firstValue("Location").map(location -> location.replaceFirst("^http://[^/]+", "")).orElse(null);
        return response.statusCode() + " " + (target != null ? target : response.body().strip());
    }

    @Test
    public void testWhatRunsNoCodeOfTheApplicationNeedsNoBusiness() {
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals("200 home page", get(context, "/index.html"));
            assertEquals("200 home page", get(context, "/"), "the welcome page is a forward");
            assertEquals("200 home page", get(context, "/shop/cart"));
            assertEquals("302 /index.html", get(context, "/old"));
            assertEquals("302 /index.html", get(context, "/older"));
            for (String method : List.of("GET", "HEAD", "POST", "OPTIONS")) {
                assertEquals(404, send(context, method, "/missing").statusCode(), method);
            }

            assertEquals("422 NO_BUSINESS_MATCHED", get(context, "/hello"));
            assertEquals("422 NO_BUSINESS_MATCHED", get(context, "/to-hello"), "the target of a forward is bound for itself");
            assertEquals("200 hello from retail", get(context, "/hello", "X-Biz-Code", "biz.retail"));
            assertEquals("200 hello from retail", get(context, "/to-hello", "X-Biz-Code", "biz.retail"));
        });
    }

    /** Asks an extension point for every request, static files included. */
    @Configuration
    static class GreetingHeader implements WebMvcConfigurer {
        @ExtensionInject
        private Greeting greeting;

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(new HandlerInterceptor() {
                @Override
                public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                    response.setHeader("X-Greeting", greeting.hello());
                    return true;
                }
            });
        }
    }

    @Test
    public void testAStaticFileIsStillBoundIfTheRequestIdentifiesABusiness() {
        runner.withUserConfiguration(GreetingHeader.class).run(context -> {
            assertNull(context.getStartupFailure());
            for (String path : List.of("/index.html", "/", "/shop/cart")) {
                HttpResponse<String> response = send(context, "GET", path, "X-Biz-Code", "biz.fresh");
                assertEquals(200, response.statusCode(), path);
                assertEquals("hello from fresh", response.headers().firstValue("X-Greeting").orElse(null), path);
            }
        });
    }
}
