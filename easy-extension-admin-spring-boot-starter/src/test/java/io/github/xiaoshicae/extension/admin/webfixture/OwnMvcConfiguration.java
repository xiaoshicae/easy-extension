package io.github.xiaoshicae.extension.admin.webfixture;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurationSupport;

/** An application that takes over the whole Spring MVC configuration, which ignores every WebMvcConfigurer. */
@Configuration
public class OwnMvcConfiguration extends WebMvcConfigurationSupport {
}
