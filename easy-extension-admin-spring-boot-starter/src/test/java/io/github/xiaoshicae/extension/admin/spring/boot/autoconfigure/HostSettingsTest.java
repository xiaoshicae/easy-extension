package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.Response;
import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.RunningHost.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * What applications commonly do to Spring MVC and to their JSON: the admin works next to it, and changes nothing for them.
 */
public class HostSettingsTest {
    private static final String LENIENT = "--easy-extension.allow-unknown-business=true";

    private static String withoutTimestamp(HttpResponse<String> response) {
        return response.statusCode() + " " + response.body().replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }

    /** The usual envelope for every JSON answer of an application. */
    @RestControllerAdvice
    static class Envelope implements ResponseBodyAdvice<Object> {
        @Override
        public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
            return true;
        }

        @Override
        public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType type, Class<? extends HttpMessageConverter<?>> converter,
                                      ServerHttpRequest request, ServerHttpResponse response) {
            return body instanceof String ? body : Map.of("status", 0, "result", body);
        }
    }

    /** Handles exceptions before Spring MVC does, and writes them in a way of its own. */
    private static ExceptionHandlerExceptionResolver resolver(HttpMessageConverter<?> converter) {
        ExceptionHandlerExceptionResolver resolver = new ExceptionHandlerExceptionResolver();
        resolver.setMessageConverters(List.of(converter));
        resolver.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return resolver;
    }

    static class TextExceptionResolver {
        @Bean
        ExceptionHandlerExceptionResolver textResolver() {
            return resolver(new StringHttpMessageConverter());
        }
    }

    static class JsonExceptionResolver {
        @Bean
        ExceptionHandlerExceptionResolver jsonResolver() {
            return resolver(new JacksonJsonHttpMessageConverter(JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.UPPER_CAMEL_CASE).build()));
        }
    }

    @RestController
    static class Orders {
        record Order(String orderNumber, List<String> orderLines) {
        }

        @GetMapping("/order")
        Order order() {
            return new Order("1", List.of());
        }

        @GetMapping("/fails")
        Order fails() {
            throw new IllegalArgumentException("bad argument");
        }

        @GetMapping("/typed")
        int typed(@RequestParam("n") int n) {
            return n;
        }
    }

    /** An application that answers in the envelope of the admin. */
    @RestController
    static class BorrowedEnvelope {
        @GetMapping("/borrowed")
        Response<Orders.Order> borrowed() {
            return Response.OK(new Orders.Order("1", List.of()));
        }
    }

    private static List<String> apiAnswers(RunningHost app) throws Exception {
        List<String> answers = new ArrayList<>();
        for (String path : List.of("/config-info", "/matcher-param", "/default-implementation", "/extension-points", "/abilities",
                "/businesses", "/businesses?offset=-1", "/businesses?offset=abc")) {
            answers.add(withoutTimestamp(app.get(API + path)));
        }
        return answers;
    }

    /** The page reads fixed field names, and a code at the top level of the answer. */
    @Test
    public void testTheApplicationsJsonSettingsDoNotReachTheApi() throws Exception {
        List<String> expected;
        try (RunningHost app = start()) {
            expected = apiAnswers(app);
            assertTrue(expected.get(0).contains("\"code\":\"A00000\""), expected.get(0));
            assertTrue(expected.get(6).startsWith("400"), expected.get(6));
        }
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, Envelope.class, Orders.class}, LENIENT)) {
            assertEquals(expected, apiAnswers(app), "an envelope around every answer");
            assertTrue(app.get("/order").body().contains("\"result\":{"), "the application keeps its envelope");
        }
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, Orders.class, BorrowedEnvelope.class}, LENIENT,
                "--spring.jackson.property-naming-strategy=SNAKE_CASE", "--spring.jackson.default-property-inclusion=non_empty")) {
            assertEquals(expected, apiAnswers(app), "other names, and empty fields left out");
            assertEquals("{\"order_number\":\"1\"}", app.get("/order").body(), "the application keeps its settings");
            assertTrue(app.get("/borrowed").body().contains("\"data\":{\"order_number\":\"1\"}"), app.get("/borrowed").body());
        }
        for (Class<?> resolver : List.of(TextExceptionResolver.class, JsonExceptionResolver.class)) {
            try (RunningHost app = start(new Class<?>[]{HostApplication.class, resolver}, LENIENT)) {
                assertEquals(expected, apiAnswers(app), resolver.getSimpleName());
            }
        }
    }

    @Test
    public void testTheApplicationAnswersTheSameWithAndWithoutTheAdmin() throws Exception {
        List<List<String>> answers = new ArrayList<>();
        for (String enable : List.of("false", "true")) {
            try (RunningHost app = start(new Class<?>[]{HostApplication.class, Orders.class}, LENIENT, "--easy-extension.admin.enable=" + enable,
                    "--logging.level.org.apache.catalina=OFF")) {
                List<String> current = new ArrayList<>();
                for (String path : List.of("/order", "/fails", "/typed?n=x", "/typed?n=1", "/unknown", "/", "/favicon.ico")) {
                    for (String method : List.of("GET", "HEAD", "OPTIONS", "POST")) {
                        HttpResponse<String> response = app.send(method, path);
                        current.add(method + " " + path + " " + response.headers().firstValue("Content-Type").orElse("-") + " "
                                + response.headers().firstValue("Allow").orElse("-") + " " + withoutTimestamp(response));
                    }
                }
                answers.add(current);
            }
        }
        assertEquals(answers.get(0), answers.get(1));
    }

    /** An application that asks for a login in an interceptor of its own. */
    @Configuration
    static class Login implements WebMvcConfigurer {
        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(new HandlerInterceptor() {
                @Override
                public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                    response.setStatus(request.getHeader("X-Login") == null ? 403 : 200);
                    return request.getHeader("X-Login") != null;
                }
            });
        }
    }

    @Test
    public void testInterceptorsOfTheApplicationProtectTheAdminAsWell() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, Login.class})) {
            for (String path : List.of(BUSINESSES, PAGE)) {
                assertEquals(403, app.status(path), path);
                assertEquals(200, app.status(path, "X-Login", "ops"), path);
            }
        }
    }

    @Configuration
    static class Prefix implements WebMvcConfigurer {
        @Override
        public void configurePathMatch(PathMatchConfigurer configurer) {
            configurer.addPathPrefix("/api", HandlerTypePredicate.forAnnotation(RestController.class));
        }
    }

    /** The API stays below the prefix, where the application may protect it, so the page cannot find it. */
    @Test
    public void testAPrefixForAllControllersIsReported() throws Exception {
        String hint = "the admin page will not find its API: the application maps it to [/api" + API + "] instead of [" + API + "]";
        assertEquals(1, LogLines.count(hint, () -> start(new Class<?>[]{HostApplication.class, Prefix.class}, "--logging.level.io.github.xiaoshicae=WARN").close()));
        assertEquals(0, LogLines.count("the admin page will not find its API", () -> start("--logging.level.io.github.xiaoshicae=WARN",
                "--easy-extension.admin.path=/ops/").close()));
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, Prefix.class}, LENIENT)) {
            assertEquals(200, app.status("/api" + BUSINESSES));
            assertEquals(404, app.status(BUSINESSES));
        }
    }

    @Configuration
    static class SameNames {
        @Bean
        String extensionInfoService() {
            return "the application's own";
        }

        @Bean
        String sourceCodeReader() {
            return "the application's own";
        }

        @Bean
        String metadataJsonReader() {
            return "the application's own";
        }
    }

    @Test
    public void testBeansOfTheApplicationMayHaveAnyName() throws Exception {
        try (RunningHost app = start(new Class<?>[]{HostApplication.class, SameNames.class})) {
            assertEquals(200, app.status(BUSINESSES));
        }
    }
}
