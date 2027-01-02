package io.github.xiaoshicae.extension.spring.boot.inheritancefixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.util.List;

/** Businesses and an ability that extend a default implementation to change one of its methods. */
@Configuration
@AutoConfigurationPackage
public class InheritanceConfig {
    public static final String WITHOUT_DEFAULT = "without-default";

    @ExtensionPoint
    public interface Order {
        String create();

        String cancel();
    }

    @DefaultImplementation
    @Profile("!" + WITHOUT_DEFAULT)
    public static class DefaultOrder implements Order {
        @Override
        public String create() {
            return "default create";
        }

        @Override
        public String cancel() {
            return "default cancel";
        }
    }

    @Ability(code = "ability.gift")
    public static class GiftAbility extends DefaultOrder implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return code.endsWith("+gift");
        }

        @Override
        public String create() {
            return "gift create";
        }
    }

    @Business(code = "biz.retail", abilities = GiftAbility.class)
    public static class RetailBusiness extends DefaultOrder implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "retail".equals(code);
        }

        @Override
        public String create() {
            return "retail create";
        }
    }

    /** All methods return void, so it needs no default implementation. */
    @ExtensionPoint
    public interface Notice {
        void send(List<String> sent);
    }

    /** No bean, because it is abstract. */
    @DefaultImplementation
    public abstract static class NoticeByMail implements Notice {
        @Override
        public void send(List<String> sent) {
            sent.add("mail");
        }
    }

    @Business(code = "biz.fresh", abilities = GiftAbility.class)
    public static class FreshBusiness extends NoticeByMail implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return code.startsWith("fresh");
        }
    }
}
