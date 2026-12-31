package io.github.xiaoshicae.extension.spring.boot.matcherfixture.explicit;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The matchers share no type, so matcher-param-type names one that serves them all; the resolver returns another such type. */
@Configuration
@AutoConfigurationPackage
public class ExplicitTypeConfig {
    public interface HasTenant {
    }

    public interface HasScene {
    }

    public record OrderParam() implements HasTenant, HasScene {
    }

    public record WebOrderParam() implements HasTenant, HasScene {
    }

    @ExtensionPoint
    public interface Point {
        String answer();
    }

    @DefaultImplementation
    public static class DefaultPoint implements Point {
        @Override
        public String answer() {
            return "default";
        }
    }

    @Ability(code = "ability.scene")
    public static class SceneAbility implements Matcher<HasScene>, Point {
        @Override
        public boolean match(HasScene param) {
            return true;
        }

        @Override
        public String answer() {
            return "scene";
        }
    }

    @Business(code = "biz.tenant", abilities = SceneAbility.class)
    public static class Tenant implements Matcher<HasTenant> {
        @Override
        public boolean match(HasTenant param) {
            return true;
        }
    }

    @Bean
    MatcherParamResolver<WebOrderParam> resolver() {
        return request -> new WebOrderParam();
    }
}
