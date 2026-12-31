package io.github.xiaoshicae.extension.spring.boot.buildonfixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** A business that changes what the default implementations answer, and one that gets it wrong. */
@Configuration
@AutoConfigurationPackage
public class BuildOnConfig {

    @ExtensionPoint
    public interface Freight {
        int freight();
    }

    @ExtensionPoint
    public interface Tax {
        int tax();
    }

    @DefaultImplementation
    public static class DefaultFreight implements Freight {
        @Override
        public int freight() {
            return 10;
        }
    }

    @Bean
    @DefaultImplementation
    public Tax standardTax() {
        return () -> 6;
    }

    @Business(code = "biz.surcharge")
    public static class Surcharge implements Matcher<String>, Freight, Tax {
        @Autowired
        private DefaultFreight defaultFreight;
        @Autowired
        @Qualifier("standardTax")
        private Tax defaultTax;

        @Override
        public boolean match(String code) {
            return "biz.surcharge".equals(code);
        }

        @Override
        public int freight() {
            return defaultFreight.freight() + 1;
        }

        @Override
        public int tax() {
            return defaultTax.tax() + 1;
        }
    }

    @Business(code = "biz.endless")
    public static class Endless implements Matcher<String>, Freight {
        @ExtensionInject
        private Freight freight;

        @Override
        public boolean match(String code) {
            return "biz.endless".equals(code);
        }

        @Override
        public int freight() {
            return freight.freight() + 1;
        }
    }
}
