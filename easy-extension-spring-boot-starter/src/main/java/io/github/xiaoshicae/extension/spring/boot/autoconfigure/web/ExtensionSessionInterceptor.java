package io.github.xiaoshicae.extension.spring.boot.autoconfigure.web;

import io.github.xiaoshicae.extension.core.Binding;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.Resolution;
import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.core.trace.ResolveTrace;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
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
import org.springframework.web.util.ServletRequestPathUtils;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;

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
 *   {@code preHandle} again, on its own thread, and is bound to the same {@link Resolution}: neither the resolver nor the
 *   matchers are asked again, so one request has one business and one set of abilities.</li>
 * </ol>
 * CORS preflight requests and the error page of the container are never bound. Static resources (which is also how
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
    private static final AtomicInteger INSTANCES = new AtomicInteger();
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
    /** Keeps what a request was resolved to for its async dispatch. One per interceptor: a request may pass several, each with its own resolver. */
    private final String resolutionAttribute = ExtensionSessionInterceptor.class.getName() + ".RESOLUTION." + INSTANCES.incrementAndGet();

    public ExtensionSessionInterceptor(ExtensionContext<T> context, MatcherParamResolver<T> resolver) {
        this.context = context;
        this.resolver = resolver;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (isNeverBound(request)) {
            bindings(request).push(UNBOUND);
            return true;
        }
        Resolution resolved = request.getDispatcherType() == DispatcherType.ASYNC ? (Resolution) request.getAttribute(resolutionAttribute) : null;
        Binding binding = resolved != null ? context.bind(resolved) : bind(resolver.resolve(request), request, handler);
        request.removeAttribute(resolutionAttribute);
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
    private Binding bind(T param, HttpServletRequest request, Object handler) {
        try {
            return context.bind(param);
        } catch (ResolutionException e) {
            if (e.reason() != ResolutionException.Reason.NO_BUSINESS_MATCHED) {
                throw e;
            }
            if (needsNoBusiness(handler)) {
                return UNBOUND;
            }
            // an application that wraps the context may throw an exception of its own, and have a handler for it
            throw e.getClass() == ResolutionException.class ? withHint(e, request) : e;
        }
    }

    /** Takes the place of the original instead of wrapping it: Tomcat prints the stack trace of the root cause only. */
    private static ResolutionException withHint(ResolutionException e, HttpServletRequest request) {
        ResolutionException hinted = new ResolutionException(e.reason(), String.format("%s; if %s %s needs no business, exclude its path instead, "
                + "e.g. with easy-extension.session-exclude-path-patterns", e.getMessage(), request.getMethod(), pathOf(request)));
        hinted.setStackTrace(e.getStackTrace());
        if (e.getCause() != null) {
            hinted.initCause(e.getCause());
        }
        return hinted;
    }

    /**
     * What the property is matched against, so without the context path. Not the pattern of the handler: excluding that of
     * a fallback such as {@code /{page}} would exclude other endpoints as well. With {@code ant_path_matcher} the path is
     * decoded, and a line break in it must not start a line of its own in the log.
     */
    private static String pathOf(HttpServletRequest request) {
        String path = ServletRequestPathUtils.hasCachedPath(request) ? ServletRequestPathUtils.getCachedPathValue(request) : request.getRequestURI();
        return path.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}]", "?");
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        closeLatest(request);
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Binding closed = closeLatest(request);
        // of nested dispatches (a forward) the innermost ends first, and the async dispatch leads to its address
        if (closed != null && request.getAttribute(resolutionAttribute) == null) {
            request.setAttribute(resolutionAttribute, closed.resolution());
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
        return isErrorPage(request) || CorsUtils.isPreFlightRequest(request);
    }

    /**
     * In a WAR it is a filter of Spring Boot that forwards to the error page, so the dispatcher type does not tell. The status
     * does: for an exception that was handled, Spring MVC sets it to 200.
     */
    private static boolean isErrorPage(HttpServletRequest request) {
        return request.getDispatcherType() == DispatcherType.ERROR
                || request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer status && status >= 400;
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

    private static Binding closeLatest(HttpServletRequest request) {
        Binding latest = bindings(request).poll();
        if (latest != null) {
            latest.close();
        }
        return latest;
    }
}
