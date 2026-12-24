package io.github.xiaoshicae.extension.spring.boot.conditionalfixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionScan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Abilities that exist only under some configurations, in a package of their own. */
@Configuration
@ExtensionScan
public class ConditionalConfig {

    @ExtensionPoint
    public interface Hook {
        void run();
    }

    abstract static class HookAbility implements Matcher<String>, Hook {
        @Override
        public boolean match(String param) {
            return true;
        }

        @Override
        public void run() {
        }
    }

    @Ability(code = "prod")
    @Profile("prod")
    static class ProdAbility extends HookAbility {
    }

    @Ability(code = "not-prod")
    @Profile("!prod")
    static class NotProdAbility extends HookAbility {
    }

    @Ability(code = "feature")
    @ConditionalOnProperty("feature.enabled")
    static class FeatureAbility extends HookAbility {
    }
}
