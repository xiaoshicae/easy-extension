package io.github.xiaoshicae.extension.spring.boot.asyncfixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The business comes from a thread-local that a servlet filter sets, as {@code doc/binding.md} suggests. The filter runs
 * once per request, so nothing is left of it when an asynchronous result comes back. And the promotion ends while a request
 * is being handled. Every endpoint answers with the discount at the start and at the end of the request.
 */
@SpringBootApplication
public class AsyncApplication {
    public static final AtomicInteger MATCHES = new AtomicInteger();
    public static final AtomicBoolean PROMOTION = new AtomicBoolean();
    private static final ThreadLocal<String> TENANT = new ThreadLocal<>();

    @ExtensionPoint
    public interface Discount {
        int percent();
    }

    @DefaultImplementation
    public static class NoDiscount implements Discount {
        @Override
        public int percent() {
            return 0;
        }
    }

    @Ability(code = "ability.promotion")
    public static class Promotion implements Matcher<String>, Discount {
        @Override
        public boolean match(String tenant) {
            return PROMOTION.get();
        }

        @Override
        public int percent() {
            return 30;
        }
    }

    @Business(code = "biz.retail", abilities = Promotion.class)
    public static class RetailBusiness implements Matcher<String> {
        @Override
        public boolean match(String tenant) {
            MATCHES.incrementAndGet();
            return "retail".equals(tenant);
        }
    }

    /** What {@code /forward} leads to. */
    @Business(code = "biz.wholesale")
    public static class WholesaleBusiness implements Matcher<String>, Discount {
        @Override
        public boolean match(String tenant) {
            return "wholesale".equals(tenant);
        }

        @Override
        public int percent() {
            return 10;
        }
    }

    @Component
    public static class TenantFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            TENANT.set(request.getHeader("X-Tenant"));
            try {
                chain.doFilter(request, response);
            } finally {
                TENANT.remove();
            }
        }
    }

    @Bean
    MatcherParamResolver<String> resolver() {
        return request -> TENANT.get();
    }

    /** What the end of a request is answered with: an exception handler runs after the asynchronous result came back. */
    private static final class Done extends RuntimeException {
        private final int percentBefore;

        private Done(int percentBefore) {
            this.percentBefore = percentBefore;
        }
    }

    @RestController
    static class Endpoints {
        @ExtensionInject
        private Discount discount;

        /** Called by every endpoint: the promotion is over from here on. */
        private Done done() {
            int percent = discount.percent();
            PROMOTION.set(false);
            return new Done(percent);
        }

        @GetMapping("/sync")
        void sync() {
            throw done();
        }

        @GetMapping("/callable")
        Callable<String> callable() {
            Done done = done();
            return () -> {
                throw done;
            };
        }

        @GetMapping("/deferred")
        DeferredResult<String> deferred() {
            Done done = done();
            DeferredResult<String> result = new DeferredResult<>();
            Thread.startVirtualThread(() -> result.setErrorResult(done));
            return result;
        }

        @GetMapping("/timeout")
        DeferredResult<String> timeout(HttpServletRequest request) {
            request.setAttribute("done", done());
            return new DeferredResult<>(1L);
        }

        /** The dispatch that comes back leads to where the request was forwarded to. */
        @GetMapping("/forward")
        void forward(HttpServletRequest request, HttpServletResponse response) throws Exception {
            TENANT.set("wholesale");
            request.getRequestDispatcher("/callable").forward(request, response);
        }

        /** The answer is on its way already when the last dispatch takes place: that may only go wrong. */
        @GetMapping("/events")
        SseEmitter events() {
            String answer = done().percentBefore + "% and sent";
            SseEmitter emitter = new SseEmitter();
            Thread.startVirtualThread(() -> {
                try {
                    emitter.send(answer);
                    emitter.complete();
                } catch (IOException e) {
                    emitter.completeWithError(e);
                }
            });
            return emitter;
        }
    }

    @RestControllerAdvice
    static class Answers {
        @ExtensionInject
        private Discount discount;

        @ExceptionHandler(Done.class)
        String answer(Done done) {
            return done.percentBefore + "% and " + discount.percent() + "%";
        }

        @ExceptionHandler(AsyncRequestTimeoutException.class)
        String timeout(HttpServletRequest request) {
            return answer((Done) request.getAttribute("done"));
        }
    }
}
