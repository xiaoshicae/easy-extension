package io.github.xiaoshicae.extension.spring.boot.warfixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Started by its main class or by a servlet container. In the latter case Spring Boot renders error pages with a filter. */
@SpringBootApplication
public class WarApplication extends SpringBootServletInitializer {

    @Override
    protected SpringApplicationBuilder configure(SpringApplicationBuilder application) {
        return application.sources(WarApplication.class);
    }

    @ExtensionPoint
    public interface Name {
        String name();
    }

    @DefaultImplementation
    public static class DefaultName implements Name {
        @Override
        public String name() {
            return "default";
        }
    }

    @Business(code = "biz.retail")
    public static class RetailBusiness implements Matcher<String>, Name {
        @Override
        public boolean match(String code) {
            return "retail".equals(code);
        }

        @Override
        public String name() {
            return "retail";
        }
    }

    @Bean
    MatcherParamResolver<String> resolver() {
        return request -> request.getHeader("X-Tenant");
    }

    @RestController
    static class Endpoints {
        @ExtensionInject
        private Name name;

        @GetMapping("/name")
        String name() {
            return name.name();
        }

        @GetMapping("/failing")
        String failing() {
            throw new IllegalStateException(name.name() + " failed");
        }
    }
}
