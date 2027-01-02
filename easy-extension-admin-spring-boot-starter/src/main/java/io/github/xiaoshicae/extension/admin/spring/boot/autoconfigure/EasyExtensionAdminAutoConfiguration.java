package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.AdminAuthenticationFilter;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.AdminAuthenticationInterceptor;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.AdminAuthenticationProvider;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth.BasicAuthAdminAuthenticationProvider;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service.ExtensionInfoService;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.MetadataJsonReader;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.SourceCodeReader;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.DelegatingWebMvcConfiguration;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

import java.util.List;
import java.util.Map;

/**
 * Auto-configuration for the easy-extension admin module.
 * <p>
 * This configuration is only activated when:
 * <ul>
 *   <li>The application is a servlet-based web application</li>
 *   <li>The property {@code easy-extension.admin.enable} is {@code true}. It is off by default: the dependency is part of
 *   the application in every environment, and the admin shows source code</li>
 * </ul>
 * The API additionally needs an {@link ExtensionContext} bean.
 */
@AutoConfiguration(after = WebMvcAutoConfiguration.class,
        afterName = "io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "easy-extension.admin.enable", havingValue = "true")
@EnableConfigurationProperties(EasyExtensionAdminConfigurationProperties.class)
public class EasyExtensionAdminAutoConfiguration {
    private static final Logger logger = LoggerFactory.getLogger(EasyExtensionAdminAutoConfiguration.class);

    @Bean("easyExtensionAdminSourceCodeReader")
    @ConditionalOnMissingBean
    public SourceCodeReader sourceCodeReader(ResourceLoader resourceLoader) {
        return new SourceCodeReader(resourceLoader);
    }

    @Bean("easyExtensionAdminMetadataJsonReader")
    @ConditionalOnMissingBean
    public MetadataJsonReader metadataJsonReader(ResourceLoader resourceLoader) {
        MetadataJsonReader reader = new MetadataJsonReader();
        reader.load(new PathMatchingResourcePatternResolver(resourceLoader));
        return reader;
    }

    @Bean("easyExtensionAdminExtensionInfoService")
    @ConditionalOnMissingBean
    @ConditionalOnBean(ExtensionContext.class)
    public ExtensionInfoService extensionInfoService(ExtensionContext<?> context, SourceCodeReader sourceCodeReader,
                                                     MetadataJsonReader metadataReader, EasyExtensionAdminConfigurationProperties properties) {
        return new ExtensionInfoService(context, sourceCodeReader, metadataReader, properties);
    }

    @Bean
    @ConditionalOnBean(ExtensionInfoService.class)
    public EasyExtensionAdminAPI easyExtensionAdminAPI(ExtensionInfoService extensionInfoService) {
        return new EasyExtensionAdminAPI(extensionInfoService);
    }

    @Bean
    @ConditionalOnMissingBean
    public EasyExtensionAdminHome easyExtensionAdminHome(EasyExtensionAdminConfigurationProperties properties) {
        return new EasyExtensionAdminHome(properties);
    }

    /**
     * Dynamically registers URL mappings for the admin home page based on the configured path.
     * This supports custom admin paths via {@code easy-extension.admin.path}.
     */
    @Bean
    public SimpleUrlHandlerMapping easyExtensionAdminHomeMapping(EasyExtensionAdminHome adminHome) {
        String path = adminHome.getRootPath();
        SimpleUrlHandlerMapping mapping = new SimpleUrlHandlerMapping();
        mapping.setUrlMap(Map.of(path, adminHome, path + "/", adminHome));
        mapping.setOrder(Ordered.HIGHEST_PRECEDENCE + 100);
        return mapping;
    }

    /**
     * The files of the page where {@link EasyExtensionWebMvcConfigurer} has no effect, because the application extends
     * {@code WebMvcConfigurationSupport}. Not elsewhere: interceptors of the application, which may ask for a login, do not
     * apply to this mapping.
     */
    @Bean
    @ConditionalOnMissingBean(DelegatingWebMvcConfiguration.class)
    SimpleUrlHandlerMapping easyExtensionAdminPageMapping(EasyExtensionAdminConfigurationProperties properties,
                                                          ResourceLoader resourceLoader) throws Exception {
        ResourceHttpRequestHandler files = new ResourceHttpRequestHandler();
        files.setLocations(List.of(resourceLoader.getResource(EasyExtensionWebMvcConfigurer.UI_LOCATION)));
        files.setCacheControl(CacheControl.noCache());
        files.afterPropertiesSet();
        return new SimpleUrlHandlerMapping(Map.of(properties.getPath() + EasyExtensionWebMvcConfigurer.UI_PATTERN, files),
                Ordered.HIGHEST_PRECEDENCE + 100);
    }

    @Bean
    static AdminApiPostProcessor easyExtensionAdminApiPostProcessor(ObjectProvider<EasyExtensionAdminConfigurationProperties> properties) {
        return new AdminApiPostProcessor(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public EasyExtensionWebMvcConfigurer easyExtensionWebMvcConfigurer(EasyExtensionAdminConfigurationProperties properties) {
        return new EasyExtensionWebMvcConfigurer(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler easyExtensionGlobalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    /**
     * Built-in HTTP Basic authentication, active as soon as a username or a password is configured; with only one of
     * them the application fails to start instead of running with an admin API that is less protected than intended.
     */
    @Bean
    @Conditional(BuiltInAuthentication.Configured.class)
    public BasicAuthAdminAuthenticationProvider basicAuthAdminAuthenticationProvider(
            EasyExtensionAdminConfigurationProperties properties) {
        return BuiltInAuthentication.provider(properties);
    }

    /**
     * A {@link MappedInterceptor} bean is picked up by every handler mapping, also when the application takes over the
     * Spring MVC configuration, and runs before the interceptors registered through a {@code WebMvcConfigurer}.
     */
    @Bean("easyExtensionAdminAuthenticationInterceptor")
    MappedInterceptor authenticationInterceptor(List<AdminAuthenticationProvider> providers,
                                                EasyExtensionAdminConfigurationProperties properties, Environment environment) {
        return new MappedInterceptor(new String[]{"/**"},
                new AdminAuthenticationInterceptor(BuiltInAuthentication.complete(providers, properties, environment)));
    }

    /**
     * Says once at startup that the admin API, which returns source code, is open. Not lazy, whatever
     * {@code spring.main.lazy-initialization} says: the callback only runs for singletons instantiated at startup.
     */
    @Bean
    @Lazy(false)
    @ConditionalOnBean(EasyExtensionAdminAPI.class)
    SmartInitializingSingleton easyExtensionAdminOpenAccessWarning(List<AdminAuthenticationProvider> providers,
                                                                   EasyExtensionAdminConfigurationProperties properties,
                                                                   EasyExtensionAdminHome adminHome, Environment environment) {
        return () -> {
            if (BuiltInAuthentication.complete(providers, properties, environment).isEmpty()) {
                logger.warn("[Easy Extension] the admin at [{}] has no authentication of its own and shows source code. Set "
                        + "easy-extension.admin.auth.basic.username and password, declare an AdminAuthenticationProvider bean, or turn "
                        + "it off with easy-extension.admin.enable=false; ignore this if the path is protected elsewhere, "
                        + "e.g. by Spring Security", adminHome.getRootPath());
            }
        };
    }

    /**
     * @deprecated not a bean method any more: the bean of this name is created by a method of this class that also knows the
     * configured credentials.
     */
    @Deprecated(since = "5.3.0", forRemoval = true)
    public MappedInterceptor easyExtensionAdminAuthenticationInterceptor(List<AdminAuthenticationProvider> providers) {
        return new MappedInterceptor(new String[]{"/**"}, new AdminAuthenticationInterceptor(providers));
    }

    /**
     * @deprecated not a bean any more, the admin API is protected by an interceptor.
     */
    @Deprecated(since = "5.1.0", forRemoval = true)
    public FilterRegistrationBean<AdminAuthenticationFilter> adminAuthenticationFilterRegistration(
            List<AdminAuthenticationProvider> providers, EasyExtensionAdminConfigurationProperties properties) {
        FilterRegistrationBean<AdminAuthenticationFilter> registration =
                new FilterRegistrationBean<>(new AdminAuthenticationFilter(providers, properties.getPath()));
        registration.addUrlPatterns("/*");
        registration.setName("easyExtensionAdminAuthenticationFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
