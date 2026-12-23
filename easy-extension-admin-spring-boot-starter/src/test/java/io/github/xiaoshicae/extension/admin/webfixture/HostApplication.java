package io.github.xiaoshicae.extension.admin.webfixture;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** Scanned by the starter: in a package of its own, away from the extension points of other tests. */
@Configuration
@EnableAutoConfiguration
@Import(HostController.class)
public class HostApplication {
    @Bean
    MatcherParamResolver<String> tenant() {
        return request -> request.getHeader("X-Tenant");
    }
}
