package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.aop.Advisor;
import org.springframework.aop.framework.autoproxy.DefaultAdvisorAutoProxyCreator;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.NameMatchMethodPointcut;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.beans.factory.config.BeanDefinition.ROLE_INFRASTRUCTURE;

/** {@code @ExtensionInject} fields of beans that are created early, and of beans with a generic superclass. */
public class ExtensionInjectFieldTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(MinimalConfig.class);

    @SuppressWarnings("unchecked")
    private static String as(String code, ApplicationContext spring, Supplier<String> call) {
        return ((ExtensionContext<String>) spring.getBean(ExtensionContext.class)).callWith(code, call::get);
    }

    static class Greeter {
        @ExtensionInject
        private Greeting greeting;
        @ExtensionInject
        private List<Greeting> all;

        String greet() {
            return greeting.hello() + " of " + all.size();
        }
    }

    static class Page {
        String title() {
            return "page";
        }
    }

    /** Spring creates all advisors, and with them the beans they need, to decide about the proxy of the very first bean. */
    @Configuration(proxyBeanMethods = false)
    static class AdvisorConfiguration {
        @Bean
        static DefaultAdvisorAutoProxyCreator proxyCreator() {
            DefaultAdvisorAutoProxyCreator creator = new DefaultAdvisorAutoProxyCreator();
            creator.setProxyTargetClass(true);
            return creator;
        }

        @Bean
        static Greeter greeter() {
            return new Greeter();
        }

        @Bean
        @Role(ROLE_INFRASTRUCTURE)
        static Advisor greetingAdvisor(Greeter greeter) {
            NameMatchMethodPointcut title = new NameMatchMethodPointcut();
            title.setMappedName("title");
            return new DefaultPointcutAdvisor(title, (MethodInterceptor) call -> greeter.greet() + ": " + call.proceed());
        }

        @Bean
        Page page() {
            return new Page();
        }
    }

    @Test
    public void testTheDependenciesOfAnAdvisorAreInjected() {
        runner.withPropertyValues("easy-extension.allow-unknown-business=true").withUserConfiguration(AdvisorConfiguration.class).run(context -> {
            assertNull(context.getStartupFailure());
            Page page = context.getBean(Page.class);
            assertEquals("hello from retail of 2: page", as("biz.retail", context, page::title));
            // the framework was needed early as well: with its configuration
            assertEquals("hello from default of 1: page", as("nobody", context, page::title));
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class PostProcessorConfiguration {
        @Bean
        static Greeter greeter() {
            return new Greeter();
        }

        @Bean
        static BeanPostProcessor needsAGreeter(Greeter greeter) {
            return new BeanPostProcessor() {
            };
        }
    }

    @Test
    public void testTheDependenciesOfAPostProcessorAreInjected() {
        runner.withUserConfiguration(PostProcessorConfiguration.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals("hello from retail of 2", as("biz.retail", context, context.getBean(Greeter.class)::greet));
        });
    }

    abstract static class Step<T> {
        @ExtensionInject
        T point;
        @ExtensionInject
        List<T> all;
        T parameter;
        List<T> allOfParameter;

        @Autowired
        void setPoints(@ExtensionInject T parameter, @ExtensionInject List<T> allOfParameter) {
            this.parameter = parameter;
            this.allOfParameter = allOfParameter;
        }
    }

    static class GreetingStep extends Step<Greeting> {
    }

    @Test
    public void testTheTypeMayBeAnArgumentOfAGenericSuperclass() {
        runner.withUserConfiguration(GreetingStep.class).run(context -> {
            assertNull(context.getStartupFailure());
            GreetingStep step = context.getBean(GreetingStep.class);
            for (Greeting greeting : List.of(step.point, step.parameter)) {
                assertEquals("hello from retail", as("biz.retail", context, greeting::hello));
            }
            for (List<Greeting> all : List.of(step.all, step.allOfParameter)) {
                assertEquals("[hello from retail, hello from default]", as("biz.retail", context, () -> all.stream().map(Greeting::hello).toList().toString()));
            }
        });
    }
}
