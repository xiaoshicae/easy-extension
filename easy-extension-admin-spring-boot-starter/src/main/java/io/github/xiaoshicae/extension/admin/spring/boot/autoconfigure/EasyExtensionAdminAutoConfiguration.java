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
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.Ordered;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;

import java.util.List;
import java.util.Map;

/**
 * Auto-configuration for the easy-extension admin module.
 * <p>
 * This configuration is only activated when:
 * <ul>
 *   <li>The application is a servlet-based web application</li>
 *   <li>The property {@code easy-extension.admin.enable} is not set to {@code false}</li>
 * </ul>
 * The API additionally needs an {@link ExtensionContext} bean.
 */
@AutoConfiguration(afterName = "io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(value = "easy-extension.admin.enable", matchIfMissing = true)
@EnableConfigurationProperties(EasyExtensionAdminConfigurationProperties.class)
public class EasyExtensionAdminAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SourceCodeReader sourceCodeReader(ResourceLoader resourceLoader) {
        return new SourceCodeReader(resourceLoader);
    }

    @Bean
    @ConditionalOnMissingBean
    public MetadataJsonReader metadataJsonReader(ResourceLoader resourceLoader) {
        MetadataJsonReader reader = new MetadataJsonReader();
        reader.load(new PathMatchingResourcePatternResolver(resourceLoader));
        return reader;
    }

    @Bean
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
    @Conditional(BasicAuthConfiguredCondition.class)
    public BasicAuthAdminAuthenticationProvider basicAuthAdminAuthenticationProvider(
            EasyExtensionAdminConfigurationProperties properties) {
        var basic = properties.getAuth().getBasic();
        return new BasicAuthAdminAuthenticationProvider(
                basic.getUsername(), basic.getPassword(), basic.getRealm());
    }

    /**
     * A {@link MappedInterceptor} bean is picked up by every handler mapping, also when the application takes over the
     * Spring MVC configuration, and runs before the interceptors registered through a {@code WebMvcConfigurer}.
     */
    @Bean
    public MappedInterceptor easyExtensionAdminAuthenticationInterceptor(List<AdminAuthenticationProvider> providers) {
        return new MappedInterceptor(new String[]{"/**"}, new AdminAuthenticationInterceptor(providers));
    }

    /**
     * @deprecated not a bean any more, see {@link #easyExtensionAdminAuthenticationInterceptor(List)}.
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

    static class BasicAuthConfiguredCondition implements Condition {
        private static final String PREFIX = "easy-extension.admin.auth.basic.";

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return StringUtils.hasLength(context.getEnvironment().getProperty(PREFIX + "username"))
                    || StringUtils.hasLength(context.getEnvironment().getProperty(PREFIX + "password"));
        }
    }
}
