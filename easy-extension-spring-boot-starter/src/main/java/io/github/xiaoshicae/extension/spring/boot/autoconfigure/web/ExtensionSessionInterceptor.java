package io.github.xiaoshicae.extension.spring.boot.autoconfigure.web;

import io.github.xiaoshicae.extension.core.Binding;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.Resolution;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.core.trace.ResolveTrace;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.mvc.ParameterizableViewController;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.servlet.view.UrlBasedViewResolver;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What "a {@link MatcherParamResolver} bean turns on automatic binding" does, spelled out. For every request that reaches
 * Spring MVC:
 * <ol>
 *   <li>{@code preHandle}: the resolver derives the matcher param from the request, the context resolves it (picks the
 *   business, evaluates the abilities) and binds the result to the handling thread;</li>
 *   <li>the controller, {@code @ControllerAdvice}s and view rendering run with that binding, so injected extension
 *   points and {@code context.first(..)} see this request's business;</li>
 *   <li>{@code afterCompletion}, or {@code afterConcurrentHandlingStarted} when the handler returned an async result:
 *   the binding is closed, because it belongs to the thread that opened it. The async dispatch goes through
 *   {@code preHandle} again, on its own thread.</li>
 * </ol>
 * CORS preflight requests and the error dispatch of the container are never bound. Static resources (which is also how
 * Spring MVC answers an unknown address, with 404) and view controllers that only forward or redirect are bound if a
 * business matches, and answered without a binding if none does.
 * Code outside Spring MVC (servlet filters, other threads, message listeners) is not covered: bind there with
 * {@link ExtensionContext#runWith(Object, Runnable)}. To register this interceptor yourself instead of declaring a
 * {@link MatcherParamResolver} bean:
 * <pre>{@code
 * registry.addInterceptor(new ExtensionSessionInterceptor<>(context, request -> OrderParam.from(request)))
 *         .addPathPatterns("/api/**");
 * }</pre>
 *
 * @param <T> matcher param type
 */
public class ExtensionSessionInterceptor<T> implements AsyncHandlerInterceptor {
    private static final Logger logger = LoggerFactory.getLogger(ExtensionSessionInterceptor.class);
    private static final String BINDINGS_ATTRIBUTE = ExtensionSessionInterceptor.class.getName() + ".BINDINGS";
    /** Stands for a dispatch that is not bound: completing it must not close the binding of the dispatch around it. */
    private static final Binding UNBOUND = new Binding() {
        @Override
        public Resolution resolution() {
            return null;
        }

        @Override
        public void close() {
            // nothing was bound
        }
    };

    private final ExtensionContext<T> context;
    private final MatcherParamResolver<T> resolver;

    public ExtensionSessionInterceptor(ExtensionContext<T> context, MatcherParamResolver<T> resolver) {
        this.context = context;
        this.resolver = resolver;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (isNeverBound(request)) {
            return true;
        }
        Binding binding = bind(resolver.resolve(request), handler);
        bindings(request).push(binding);
        if (binding == UNBOUND) {
            logger.debug("[Easy Extension] {} {} identifies no business and needs none: not bound", request.getMethod(), request.getRequestURI());
        } else if (logger.isDebugEnabled()) {
            logger.debug("[Easy Extension] bound {} {} to thread [{}], business [{}]; unbound when the request completes",
                    request.getMethod(), request.getRequestURI(), Thread.currentThread().getName(), businessOf(binding));
        }
        return true;
    }

    /** Any other failure, e.g. of the resolver, which may refuse a request on purpose, is an error for every handler. */
    private Binding bind(T param, Object handler) {
        try {
            return context.bind(param);
        } catch (ResolutionException e) {
            if (e.reason() == ResolutionException.Reason.NO_BUSINESS_MATCHED && needsNoBusiness(handler)) {
                return UNBOUND;
            }
            throw e;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (!isNeverBound(request)) {
            closeLatest(request);
        }
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!isNeverBound(request)) {
            closeLatest(request);
        }
    }

    // logging must never break a request: tolerate custom bindings without a resolution or a trace
    private static String businessOf(Binding binding) {
        Resolution resolution = binding.resolution();
        ResolveTrace trace = resolution == null ? null : resolution.trace();
        return trace == null ? null : trace.matchedBusinessCode();
    }

    /**
     * The container's error page is rendered after the request failed, possibly because no business matched. A CORS
     * preflight only announces the headers of the actual request, so the one that identifies the business has no value yet.
     */
    private static boolean isNeverBound(HttpServletRequest request) {
        return request.getDispatcherType() == DispatcherType.ERROR || CorsUtils.isPreFlightRequest(request);
    }

    /**
     * Handlers that run no code of the application. The request a forward leads to comes through this interceptor again,
     * and is bound there if its own handler needs it.
     */
    private static boolean needsNoBusiness(Object handler) {
        if (handler instanceof ParameterizableViewController controller) {
            String view = controller.getViewName();
            return controller.getView() instanceof RedirectView || view != null
                    && (view.startsWith(UrlBasedViewResolver.FORWARD_URL_PREFIX) || view.startsWith(UrlBasedViewResolver.REDIRECT_URL_PREFIX));
        }
        return handler instanceof ResourceHttpRequestHandler;
    }

    @SuppressWarnings("unchecked")
    private static Deque<Binding> bindings(HttpServletRequest request) {
        Deque<Binding> bindings = (Deque<Binding>) request.getAttribute(BINDINGS_ATTRIBUTE);
        if (bindings == null) {
            bindings = new ArrayDeque<>();
            request.setAttribute(BINDINGS_ATTRIBUTE, bindings);
        }
        return bindings;
    }

    private static void closeLatest(HttpServletRequest request) {
        Deque<Binding> bindings = bindings(request);
        if (!bindings.isEmpty()) {
            bindings.pop().close();
        }
    }
}
