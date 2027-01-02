package io.github.xiaoshicae.extension.spring.boot.libraryfixture;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * What a company's own starter may contain: every application that uses it identifies the business in the same way. Spring
 * Boot sorts auto-configurations by name, and this one comes after those of the framework.
 */
@AutoConfiguration
public class LibraryAutoConfiguration {
    @Bean
    MatcherParamResolver<String> libraryResolver() {
        return request -> request.getHeader("X-Biz-Code");
    }
}
