package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.Consts;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.web.method.support.HandlerMethodReturnValueHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.handler.HandlerExceptionResolverComposite;
import org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.stream.Stream;

/**
 * Fits the admin API into the Spring MVC configuration of the application, whatever that is.
 * <p>
 * Only the answers are written differently, see {@link AdminResponseHandler}. Interceptors, aspects and controller advices
 * of the application apply to the admin API like to its own controllers, because they may be what protects it.
 * </p>
 */
final class AdminApiPostProcessor implements BeanPostProcessor {
    private static final Logger logger = LoggerFactory.getLogger(AdminApiPostProcessor.class);

    private final AdminResponseHandler responseHandler = new AdminResponseHandler();
    private final ObjectProvider<EasyExtensionAdminConfigurationProperties> properties;

    AdminApiPostProcessor(ObjectProvider<EasyExtensionAdminConfigurationProperties> properties) {
        this.properties = properties;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        // a handler that a WebMvcConfigurer adds comes after the one for @ResponseBody, and is never asked
        if (bean instanceof RequestMappingHandlerAdapter adapter && adapter.getReturnValueHandlers() != null) {
            adapter.setReturnValueHandlers(withResponseHandler(adapter.getReturnValueHandlers()));
        } else if (bean instanceof HandlerExceptionResolverComposite composite) {
            composite.getExceptionResolvers().forEach(this::addTo);
        } else if (bean instanceof ExceptionHandlerExceptionResolver resolver) {
            addTo(resolver);
        } else if (bean instanceof RequestMappingHandlerMapping mapping) {
            checkPath(mapping);
        }
        return bean;
    }

    private void addTo(HandlerExceptionResolver resolver) {
        if (resolver instanceof ExceptionHandlerExceptionResolver methods && methods.getReturnValueHandlers() != null) {
            methods.setReturnValueHandlers(withResponseHandler(methods.getReturnValueHandlers().getHandlers()));
        }
    }

    private List<HandlerMethodReturnValueHandler> withResponseHandler(List<HandlerMethodReturnValueHandler> handlers) {
        return Stream.concat(Stream.of(responseHandler), handlers.stream()).toList();
    }

    /** The page asks for the API next to itself. A prefix is not taken off: the application may protect what is below it. */
    private void checkPath(RequestMappingHandlerMapping mapping) {
        String expected = properties.getObject().getPath() + Consts.API_URL_SUFFIX;
        mapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> EasyExtensionAdminAPI.class.isAssignableFrom(entry.getValue().getBeanType()))
                .flatMap(entry -> entry.getKey().getPatternValues().stream())
                .filter(path -> path.endsWith(expected + "/config-info") && !path.startsWith(expected))
                .findFirst()
                .ifPresent(path -> logger.warn("[Easy Extension] the admin page will not find its API: the application maps it to [{}] "
                                + "instead of [{}]. Leave out the package {} where a prefix is added to all controllers, e.g. in the "
                                + "predicate given to PathMatchConfigurer.addPathPrefix",
                        path.substring(0, path.lastIndexOf('/')), expected, EasyExtensionAdminAPI.class.getPackageName()));
    }
}
