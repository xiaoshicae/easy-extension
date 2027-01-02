package io.github.xiaoshicae.extension.spring.boot.aotfixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.annotation.Self;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.aotfixture.hidden.Sealing;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

/**
 * Runs in a JVM of its own: calls itself once for every business, prints the answers and ends.
 */
@SpringBootApplication
public class ProcessedApplication {

    @ExtensionPoint
    public interface Greeting {
        String greet();
    }

    @DefaultImplementation
    public static class Hello implements Greeting {
        @Override
        public String greet() {
            return "hello";
        }
    }

    @Ability(code = "ability.polite")
    public static class Polite implements Matcher<String>, Greeting {
        @Override
        public boolean match(String code) {
            return true;
        }

        @Override
        public String greet() {
            return "good day";
        }
    }

    @Business(code = "biz.shop", abilities = {Polite.class, Self.class})
    public static class Shop implements Matcher<String>, Greeting {
        @Override
        public boolean match(String code) {
            return "biz.shop".equals(code);
        }

        @Override
        public String greet() {
            return "welcome";
        }
    }

    @ExtensionPoint
    public interface Price<T> {
        String of(T item);
    }

    @DefaultImplementation
    public static class ListPrice implements Price<Object> {
        @Override
        public String of(Object item) {
            return "list price of " + item;
        }
    }

    /** Declares exactly what {@link Endpoint} asks for, but only answers for its own business. */
    @Business(code = "biz.outlet")
    public static class Outlet implements Matcher<String>, Price<String> {
        @Override
        public boolean match(String code) {
            return "biz.outlet".equals(code);
        }

        @Override
        public String of(String item) {
            return "half the price of " + item;
        }
    }

    @Bean
    MatcherParamResolver<String> resolver() {
        return request -> request.getHeader("X-Biz");
    }

    /** What many libraries do: look for beans of some type while there are only definitions. */
    @Bean
    static BeanFactoryPostProcessor library() {
        return beanFactory -> beanFactory.getBeanNamesForType(Runnable.class);
    }

    @RestController
    public static class Endpoint {
        @ExtensionInject
        private Greeting first;
        private final List<Greeting> all;
        private final Price<String> price;
        private final Sealing sealing;

        Endpoint(@ExtensionInject List<Greeting> all, @ExtensionInject ObjectProvider<Price<String>> price, Sealing sealing) {
            this.all = all;
            this.price = price.getObject();
            this.sealing = sealing;
        }

        @GetMapping("/greet")
        String greet() {
            return first.greet() + " of " + all.stream().map(Greeting::greet).toList() + ", " + price.of("tea") + ", " + sealing.seal();
        }
    }

    public static void main(String[] args) throws Exception {
        try (ConfigurableApplicationContext context = SpringApplication.run(ProcessedApplication.class, args)) {
            URI uri = URI.create("http://127.0.0.1:" + context.getEnvironment().getProperty("local.server.port") + "/greet");
            for (String business : List.of("biz.shop", "biz.outlet", "biz.unknown")) {
                HttpRequest request = HttpRequest.newBuilder(uri).header("X-Biz", business).build();
                System.out.println(business + ": " + HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body());
            }
        }
    }
}
