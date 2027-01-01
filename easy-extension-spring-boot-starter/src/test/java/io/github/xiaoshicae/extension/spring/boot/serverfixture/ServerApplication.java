package io.github.xiaoshicae.extension.spring.boot.serverfixture;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * An application that answers requests in every way Spring MVC offers. Each answer names the business that the extension
 * points saw, as {@code business/price}: the price is negative if the ability that negates it took part.
 */
@SpringBootApplication
@EnableAsync
public class ServerApplication {
    public static final int BUSINESSES = 20;

    public record Param(String code, boolean negate) {
    }

    @ExtensionPoint
    public interface Name {
        String name();
    }

    @ExtensionPoint
    public interface Price {
        int price();
    }

    @DefaultImplementation
    public static class Defaults implements Name, Price {
        @Override
        public String name() {
            return "default";
        }

        @Override
        public int price() {
            return 5;
        }
    }

    @Ability(code = "ability.negate")
    public static class Negate implements Matcher<Param>, Price {
        @Override
        public boolean match(Param param) {
            return param.negate();
        }

        @Override
        public int price() {
            return -5;
        }
    }

    private record NamedBusiness(String name) implements Name {
    }

    @Bean
    static BeanFactoryPostProcessor businesses() {
        return factory -> {
            for (int i = 0; i < BUSINESSES; i++) {
                String code = "biz." + i;
                factory.registerSingleton("business" + i, BusinessDefinition.<Param>of(code, param -> code.equals(param.code()),
                        new NamedBusiness(code)).ability("ability.negate").self());
            }
        };
    }

    @Bean
    MatcherParamResolver<Param> resolver() {
        return request -> new Param(request.getHeader("X-Biz"), request.getHeader("X-Negate") != null);
    }

    /** Runs after the interceptor of the framework, and stops requests that ask for it. */
    @Component
    public static class Gate implements WebMvcConfigurer, HandlerInterceptor {
        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(this);
        }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if ("error".equals(request.getHeader("X-Stop"))) {
                throw new UnsupportedOperationException("stopped");
            }
            if (request.getHeader("X-Stop") != null) {
                response.setStatus(403);
                return false;
            }
            return true;
        }
    }

    @Bean
    RouterFunction<ServerResponse> functional(@ExtensionInject Name name, @ExtensionInject Price price) {
        return RouterFunctions.route().GET("/functional", request -> ServerResponse.ok().body(name.name() + "/" + price.price())).build();
    }

    @Service
    public static class Later {
        @ExtensionInject
        private Name name;
        @ExtensionInject
        private Price price;

        @Async
        public CompletableFuture<String> answer() {
            return CompletableFuture.completedFuture(name.name() + "/" + price.price());
        }
    }

    @RestController
    public static class Endpoints {
        private final ExecutorService ownThreads = Executors.newFixedThreadPool(4);
        private final ExtensionContext<Param> context;
        private final Name name;
        private final List<Name> names;
        private final Price price;
        private final Later later;

        Endpoints(ExtensionContext<Param> context, @ExtensionInject Name name, @ExtensionInject List<Name> names,
                  @ExtensionInject Price price, Later later) {
            this.context = context;
            this.name = name;
            this.names = names;
            this.price = price;
            this.later = later;
        }

        @PreDestroy
        void stop() {
            ownThreads.shutdownNow();
        }

        private String answer() {
            String first = name.name();
            Thread.yield(); // invite another request in between
            return first.equals(names.get(0).name()) ? first + "/" + price.price() : "torn between " + first + " and " + names.get(0).name();
        }

        @GetMapping("/sync")
        String sync() {
            return answer();
        }

        @GetMapping("/nested")
        String nested(@RequestParam("other") String other) {
            String before = answer();
            String inner = context.callWith(new Param(other, false), name::name);
            return inner.equals(other) && before.equals(answer()) ? before : "nested " + before + ", " + inner + ", " + answer();
        }

        @GetMapping("/callable")
        Callable<String> callable() {
            return this::answer;
        }

        @GetMapping("/deferred")
        DeferredResult<String> deferred() {
            DeferredResult<String> result = new DeferredResult<>();
            ownThreads.execute(context.wrap(() -> result.setResult(answer())));
            return result;
        }

        @GetMapping("/future")
        CompletableFuture<String> future() {
            return later.answer();
        }

        @GetMapping("/stream")
        StreamingResponseBody stream() {
            return out -> out.write(answer().getBytes(StandardCharsets.UTF_8));
        }

        @GetMapping("/events")
        SseEmitter events() {
            SseEmitter emitter = new SseEmitter();
            ownThreads.execute(context.wrap(() -> {
                try {
                    emitter.send(answer());
                    emitter.complete();
                } catch (Exception e) {
                    emitter.completeWithError(e);
                }
            }));
            return emitter;
        }

        @GetMapping("/forward")
        void forward(HttpServletRequest request, HttpServletResponse response) throws Exception {
            request.getRequestDispatcher("/sync").forward(request, response);
        }

        @GetMapping("/timeout")
        DeferredResult<String> timeout() {
            String before = answer();
            DeferredResult<String> result = new DeferredResult<>(1L);
            result.onTimeout(() -> result.setResult(before));
            return result;
        }

        @GetMapping("/failing")
        String failing() {
            throw new IllegalStateException("on purpose");
        }

        /** Forgets to close what it bound. */
        @GetMapping("/free/careless")
        String careless() {
            context.bind(new Param("biz.0", false));
            return Thread.currentThread().getName();
        }

        /** Not bound: a business in the answer belongs to an earlier request on the same thread. */
        @GetMapping("/free")
        String free() {
            return context.isBound() ? "left behind: " + context.current().trace().matchedBusinessCode() : "nothing bound";
        }
    }

    @RestControllerAdvice
    public static class Errors {
        @ExtensionInject
        private Name name;
        @ExtensionInject
        private Price price;

        @ExceptionHandler(IllegalStateException.class)
        ResponseEntity<String> handle(IllegalStateException e) {
            return ResponseEntity.ok(name.name() + "/" + price.price());
        }
    }
}
