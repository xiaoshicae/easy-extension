package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.Consts;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Static resources and CORS of the admin UI. Everything is registered below the admin path: the module must not answer
 * for paths of the host application.
 */
public class EasyExtensionWebMvcConfigurer implements WebMvcConfigurer {
    private static final String UI_PATTERN = "/easy-extension-admin-ui/**";
    // not META-INF/resources: Spring Boot serves that by itself, also when the admin is off
    private static final String UI_LOCATION = "classpath:/META-INF/easy-extension/admin-ui/";
    private static final String API_PATTERN = Consts.API_URL_SUFFIX + "/**";
    private static final long CORS_MAX_AGE_SECONDS = 24 * 60 * 60;

    private final EasyExtensionAdminConfigurationProperties properties;

    public EasyExtensionWebMvcConfigurer(EasyExtensionAdminConfigurationProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (properties.getAllowedOrigins().isEmpty()) {
            return; // a mapping without origins would allow all of them
        }
        registry.addMapping(properties.getPath() + API_PATTERN)
                .allowedOriginPatterns(properties.getAllowedOrigins().toArray(new String[0]))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(CORS_MAX_AGE_SECONDS);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // no-cache: the browser revalidates every request; unchanged files still answer 304
        registry.addResourceHandler(properties.getPath() + UI_PATTERN)
                .addResourceLocations(UI_LOCATION)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(false);
    }
}
