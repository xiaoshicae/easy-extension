package io.github.xiaoshicae.extension.spring.boot.genericfixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** An extension point with a type parameter. By default, retail is the only one that says what it is. */
@Configuration
@AutoConfigurationPackage
public class GenericConfig {
    public static final String SECOND_BUSINESS = "second";

    public record Order(int amount) {
    }

    @ExtensionPoint
    public interface Price<T> {
        String price(T item);
    }

    @DefaultImplementation
    public static class DefaultPrice<T> implements Price<T> {
        @Override
        public String price(T item) {
            return "default price";
        }
    }

    @Business(code = "biz.retail")
    public static class RetailBusiness implements Matcher<String>, Price<Order> {
        @Override
        public boolean match(String code) {
            return "retail".equals(code);
        }

        @Override
        public String price(Order order) {
            return "retail price";
        }
    }

    @Business(code = "biz.fresh")
    public static class FreshBusiness implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "fresh".equals(code);
        }
    }

    @Business(code = "biz.wholesale")
    @Profile(SECOND_BUSINESS)
    public static class WholesaleBusiness implements Matcher<String>, Price<Order> {
        @Override
        public boolean match(String code) {
            return "wholesale".equals(code);
        }

        @Override
        public String price(Order order) {
            return "wholesale price";
        }
    }
}
