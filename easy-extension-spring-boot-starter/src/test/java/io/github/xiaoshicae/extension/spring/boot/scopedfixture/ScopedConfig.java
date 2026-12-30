package io.github.xiaoshicae.extension.spring.boot.scopedfixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.config.Scope;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.core.Ordered;

import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Providers in a scope like the {@code @RefreshScope} of Spring Cloud: a new instance after every refresh, with the
 * configuration of that moment.
 */
@Configuration
@AutoConfigurationPackage
public class ScopedConfig {
    /** What the instances created from now on are configured with. */
    public static volatile String price = "5";

    public static class RefreshableScope implements Scope, BeanDefinitionRegistryPostProcessor, Ordered {
        private final Map<String, Object> beans = new ConcurrentHashMap<>();
        private final java.util.Set<String> proxies = new TreeSet<>();

        /** The order of Spring Cloud. */
        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE - 100;
        }

        /** Where the scope of Spring Cloud adds a lock to the proxies, so that a refresh waits for the calls that are running. */
        @Override
        public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
            for (String name : registry.getBeanDefinitionNames()) {
                if (registry.getBeanDefinition(name) instanceof RootBeanDefinition definition && definition.getDecoratedDefinition() != null) {
                    proxies.add(name);
                }
            }
        }

        @Override
        public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
            beanFactory.registerScope("refreshable", this);
        }

        /** Names of the proxies the scope could add a lock to. */
        public java.util.Set<String> proxies() {
            return proxies;
        }

        public void refresh() {
            beans.clear();
        }

        /** Names of the instances created so far. */
        public java.util.Set<String> created() {
            return beans.keySet();
        }

        @Override
        public Object get(String name, ObjectFactory<?> objectFactory) {
            Object bean = beans.get(name);
            if (bean == null) {
                bean = objectFactory.getObject();
                beans.put(name, bean);
            }
            return bean;
        }

        @Override
        public Object remove(String name) {
            return beans.remove(name);
        }

        @Override
        public void registerDestructionCallback(String name, Runnable callback) {
        }

        @Override
        public Object resolveContextualObject(String key) {
            return null;
        }

        @Override
        public String getConversationId() {
            return null;
        }
    }

    @Bean
    static RefreshableScope refreshableScope() {
        return new RefreshableScope();
    }

    @ExtensionPoint
    public interface Freight {
        String freight();
    }

    @ExtensionPoint
    public interface Gift {
        String gift();
    }

    @ExtensionPoint
    public interface Tax {
        String tax();
    }

    @DefaultImplementation
    @org.springframework.context.annotation.Scope(value = "refreshable", proxyMode = ScopedProxyMode.TARGET_CLASS)
    public static class DefaultFreight implements Freight {
        private final String configured = price;

        @Override
        public String freight() {
            return "default " + configured;
        }
    }

    @Bean
    @DefaultImplementation
    @org.springframework.context.annotation.Scope(value = "refreshable", proxyMode = ScopedProxyMode.TARGET_CLASS)
    public Tax tax() {
        String configured = price;
        return () -> "tax " + configured;
    }

    @Bean
    @DefaultImplementation
    public Gift gift() {
        return () -> "no gift";
    }

    /** Spring registers a {@code @Bean} method that returns null, too. */
    @Bean
    @DefaultImplementation
    public Gift missing() {
        return null;
    }

    @Ability(code = "ability.gift")
    @org.springframework.context.annotation.Scope(value = "refreshable", proxyMode = ScopedProxyMode.TARGET_CLASS)
    public static class GiftAbility implements Matcher<String>, Gift {
        private final String configured = price;

        @Override
        public boolean match(String code) {
            return true;
        }

        @Override
        public String gift() {
            return "gift " + configured;
        }
    }

    @Business(code = "biz.class-proxy", abilities = GiftAbility.class)
    @org.springframework.context.annotation.Scope(value = "refreshable", proxyMode = ScopedProxyMode.TARGET_CLASS)
    public static class ClassProxied implements Matcher<String>, Freight {
        private final String configured = price;

        @Override
        public boolean match(String code) {
            return "biz.class-proxy".equals(code);
        }

        @Override
        public String freight() {
            return "class-proxy " + configured;
        }
    }

    /** Only its target carries the annotation: the proxy implements the interfaces, it is no subclass. */
    @Business(code = "biz.interface-proxy", abilities = GiftAbility.class)
    @org.springframework.context.annotation.Scope(value = "refreshable", proxyMode = ScopedProxyMode.INTERFACES)
    public static class InterfaceProxied implements Matcher<String>, Freight {
        private final String configured = price;

        @Override
        public boolean match(String code) {
            return "biz.interface-proxy".equals(code);
        }

        @Override
        public String freight() {
            return "interface-proxy " + configured;
        }
    }

    /** Spring subclasses it to implement the lookup method. */
    @Business(code = "biz.lookup")
    public static class WithLookup implements Matcher<String>, Freight {
        @Lookup("gift")
        protected Gift currentGift() {
            return null;
        }

        @Override
        public boolean match(String code) {
            return "biz.lookup".equals(code);
        }

        @Override
        public String freight() {
            return "lookup " + currentGift().gift();
        }
    }

    /** Not scoped, and with an equals that cannot take null: the framework has no reason to call it. */
    @Business(code = "biz.plain")
    public static class Plain implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "biz.plain".equals(code);
        }

        @Override
        public boolean equals(Object other) {
            return other.getClass() == Plain.class;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }
}
