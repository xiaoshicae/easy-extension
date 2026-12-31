package io.github.xiaoshicae.extension.spring.boot.scopedfixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring subclasses it, because calls between its bean methods have to return the beans. This takes at least one such
 * method, and that component scanning or an import registers the class before the framework scans.
 */
@Configuration
@Business(code = "biz.configuration")
public class ConfigurationBusiness implements Matcher<String> {
    @Override
    public boolean match(String code) {
        return "biz.configuration".equals(code);
    }

    @Bean
    public StringBuilder note() {
        return new StringBuilder();
    }
}
