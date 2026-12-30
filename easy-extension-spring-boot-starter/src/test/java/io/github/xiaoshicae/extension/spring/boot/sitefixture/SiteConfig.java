package io.github.xiaoshicae.extension.spring.boot.sitefixture;

import io.github.xiaoshicae.extension.core.exception.ResolutionException;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** A web application with pages of its own. In a package of its own, because auto-configuration scans it. */
@Configuration
@EnableAutoConfiguration
public class SiteConfig implements WebMvcConfigurer {

    @Bean
    MatcherParamResolver<String> resolver() {
        return request -> request.getHeader("X-Biz-Code");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/shop/{page}").setViewName("forward:/index.html");
        registry.addViewController("/to-hello").setViewName("forward:/hello");
        registry.addRedirectViewController("/old", "/index.html");
        registry.addViewController("/older").setViewName("redirect:/index.html");
    }

    @RestController
    static class Hello {
        @ExtensionInject
        private Greeting greeting;

        @GetMapping("/hello")
        String hello() {
            return greeting.hello();
        }
    }

    @RestControllerAdvice
    static class Errors {
        @ExceptionHandler(ResolutionException.class)
        ResponseEntity<String> handle(ResolutionException e) {
            return ResponseEntity.status(422).body(e.reason().name());
        }
    }
}
