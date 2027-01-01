package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.catalog.DefaultImplementationInfo;
import io.github.xiaoshicae.extension.core.catalog.ExtensionCatalog;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.DeferredExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionConfigurationProperties;
import io.github.xiaoshicae.extension.spring.boot.declarationfixture.Declarations.*;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.*;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.support.DelegatingIntroductionInterceptor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.github.xiaoshicae.extension.spring.boot.autoconfiguration.InheritedDefaultWarning.answersForAll;
import static io.github.xiaoshicae.extension.spring.boot.autoconfiguration.InheritedDefaultWarning.warnings;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Spring also finds the annotations of a superclass. A class that says itself what it is, is only that; without an
 * annotation of its own it is taken for what its superclass is, as always.
 */
public class InheritedAnnotationsTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(InheritanceConfig.class);
    private final ApplicationContextRunner withoutDefault = runner.withPropertyValues("spring.profiles.active=" + InheritanceConfig.WITHOUT_DEFAULT);

    @SuppressWarnings("unchecked")
    private static ExtensionContext<String> extensionContext(ApplicationContext spring) {
        return spring.getBean(ExtensionContext.class);
    }

    private static List<String> order(ApplicationContext spring, String code) {
        Order order = extensionContext(spring).resolve(code).first(Order.class);
        return List.of(order.create(), order.cancel());
    }

    private static String refused(ApplicationContextRunner runner) {
        List<String> message = new ArrayList<>();
        runner.run(context -> message.add(assertInstanceOf(RegistrationException.class, context.getStartupFailure()).getMessage()));
        return message.get(0);
    }

    @Test
    public void testABusinessOrAnAbilityMayExtendTheDefaultImplementation() {
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(List.of("retail create", "default cancel"), order(context, "retail"));
            assertEquals(List.of("gift create", "default cancel"), order(context, "fresh+gift"));
            assertEquals(List.of("default create", "default cancel"), order(context, "fresh"));
        });
    }

    @Test
    public void testAnAbilityAndABusinessMayExtendEachOther() {
        runner.withUserConfiguration(AbilityOfABusiness.class).run(context -> {
            assertNull(context.getStartupFailure());
            ExtensionCatalog catalog = extensionContext(context).catalog();
            assertEquals(List.of(2, 2), List.of(catalog.abilities().size(), catalog.businesses().size()));
        });
        runner.withUserConfiguration(BusinessOfAnAbility.class).run(context -> {
            assertNull(context.getStartupFailure());
            ExtensionCatalog catalog = extensionContext(context).catalog();
            assertEquals(List.of(1, 3), List.of(catalog.abilities().size(), catalog.businesses().size()));
            assertEquals(List.of("gift create", "default cancel"), order(context, "gift only"));
        });
    }

    /** E.g. for transactions: the class of such a proxy has no annotation of its own. */
    private static BeanPostProcessor proxies(boolean ofTheClass, Class<?>... types) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (Stream.of(types).noneMatch(type -> type.isInstance(bean))) {
                    return bean;
                }
                ProxyFactory factory = new ProxyFactory(bean);
                factory.setProxyTargetClass(ofTheClass);
                return factory.getProxy();
            }
        };
    }

    @Configuration
    static class ClassProxies {
        @Bean
        static BeanPostProcessor proxies() {
            return InheritedAnnotationsTest.proxies(true, Order.class);
        }
    }

    /** As with {@code spring.aop.proxy-target-class=false}. */
    @Configuration
    static class InterfaceProxies {
        @Bean
        static BeanPostProcessor proxies() {
            return InheritedAnnotationsTest.proxies(false, Order.class, Matcher.class);
        }
    }

    @Test
    public void testAProxyOfSpringMayExtendTheDefaultImplementation() {
        runner.withUserConfiguration(ScopedBusiness.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(List.of("scoped create", "default cancel"), order(context, "scoped"));
        });
        for (Class<?> proxies : List.of(ClassProxies.class, InterfaceProxies.class)) {
            runner.withUserConfiguration(proxies).run(context -> {
                assertNull(context.getStartupFailure());
                assertEquals(List.of("retail create", "default cancel"), order(context, "retail"));
                assertEquals(List.of("gift create", "default cancel"), order(context, "fresh+gift"));
                assertEquals(List.of("default create", "default cancel"), order(context, "fresh"));
            });
        }
    }

    @Configuration
    static class PlainMethod {
        @Bean
        SpecialAbility special() {
            return new SpecialAbility();
        }
    }

    @Test
    public void testItDoesNotMatterHowTheBeanIsDeclared() {
        for (ApplicationContextRunner declaration : List.of(runner.withUserConfiguration(PlainMethod.class), runner.withUserConfiguration(SpecialAbility.class),
                runner.withInitializer(context -> context.getBeanFactory().registerSingleton("special", new SpecialAbility())))) {
            declaration.run(context -> {
                assertNull(context.getStartupFailure());
                assertEquals(2, extensionContext(context).catalog().abilities().size());
                assertEquals(List.of("default create", "default cancel"), order(context, "fresh"));
            });
        }
    }

    @Test
    public void testAnInterfaceMayHaveTheAnnotation() {
        runner.withUserConfiguration(RemoteOrderBusiness.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(List.of("remote create", "remote cancel"), order(context, "remote"));
            assertEquals(List.of("default create", "default cancel"), order(context, "fresh"));
        });
    }

    @Test
    public void testADefaultImplementationMayExtendABusiness() {
        withoutDefault.withUserConfiguration(DefaultOfABusiness.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(List.of("retail create", "default cancel"), order(context, "fresh"));
            assertEquals(2, extensionContext(context).catalog().businesses().size());
        });
    }

    /** As before, so that the application still starts; but nobody may expect it. Nothing is said about the orders, they have a default. */
    @Test
    public void testABusinessAnswersForTheOthersWhereNothingElseDoes() {
        for (ApplicationContextRunner proxied : List.of(runner, runner.withUserConfiguration(InterfaceProxies.class))) {
            List<String> warnings = warnings(() -> proxied.run(context -> {
                List<String> sent = new ArrayList<>();
                extensionContext(context).resolve("retail").first(Notice.class).send(sent);
                assertEquals(List.of("mail"), sent);
                assertEquals(Set.of(DefaultOrder.class, FreshBusiness.class), extensionContext(context).catalog().defaultImplementations().stream()
                        .map(DefaultImplementationInfo::implementationClass).collect(Collectors.toSet()));
            }));
            assertEquals(List.of(answersForAll(FreshBusiness.class, NoticeByMail.class, Notice.class)), warnings);
        }
        for (ApplicationContextRunner proxied : List.of(withoutDefault, withoutDefault.withUserConfiguration(InterfaceProxies.class))) {
            assertEquals("extension point [" + Order.class.getName() + "] has more than one default implementation: [" + GiftAbility.class.getName()
                    + "] and [" + RetailBusiness.class.getName() + "]", refused(proxied));
        }
    }

    /** If the annotation has been forgotten, a business must not just be missing. */
    @Test
    public void testAClassWithoutAnAnnotationOfItsOwnIsNotIgnored() {
        assertEquals("ability [" + UnmarkedAbility.class.getName() + "] must be annotated with @Ability",
                refused(runner.withUserConfiguration(UnmarkedAbility.class)));
        assertEquals("business [" + UnmarkedBusiness.class.getName() + "] must be annotated with @Business",
                refused(runner.withUserConfiguration(UnmarkedBusiness.class)));
        for (ApplicationContextRunner proxied : List.of(withoutDefault, withoutDefault.withUserConfiguration(InterfaceProxies.class))) {
            assertEquals("extension point [" + Order.class.getName() + "] has more than one default implementation: [" + UnmarkedOrder.class.getName()
                    + "] and [" + FallbackOrder.class.getName() + "]", refused(proxied.withUserConfiguration(UnmarkedOrder.class, FallbackOrder.class)));
        }
    }

    /** E.g. for an audit. What Spring itself puts around a bean leads to the class behind it, this does not. */
    @Configuration
    static class ForeignProxies {
        @Bean
        static BeanPostProcessor audit() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return !(bean instanceof FreshBusiness) ? bean : Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Matcher.class},
                            (proxy, method, args) -> method.invoke(bean, args));
                }
            };
        }
    }

    @Test
    public void testABusinessBehindAForeignProxyIsNotIgnored() {
        String message = refused(runner.withUserConfiguration(ForeignProxies.class));
        assertTrue(message.startsWith("business [") && message.endsWith("] must be annotated with @Business"), message);
    }

    @Configuration
    static class BusinessBehindAProxy extends InterfaceProxies {
        @Bean
        RemoteOrderBusiness remote() {
            return new RemoteOrderBusiness();
        }
    }

    /** Another bean of the same name, which Spring does find as a business. */
    @Configuration
    static class ScopedBusinessOfAParent {
        @Bean
        @Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS)
        RemoteOrderBusiness remote() {
            return new RemoteOrderBusiness();
        }
    }

    /** What the method of a bean returns is no longer known behind such a proxy, only the annotations of the interfaces are. */
    @Test
    public void testABusinessThatIsOnlyFoundAsADefaultImplementationIsNotIgnored() {
        new ApplicationContextRunner().withUserConfiguration(ScopedBusinessOfAParent.class).run(parent -> {
            for (ApplicationContextRunner child : List.of(runner, runner.withParent(parent))) {
                String message = refused(child.withUserConfiguration(BusinessBehindAProxy.class));
                assertTrue(message.startsWith("extension point [" + Order.class.getName() + "] has more than one default implementation: ["), message);
            }
        });
    }

    @Configuration
    static class AbilityWithADefinition extends InterfaceProxies {
        @Bean
        PlainAbility special() {
            return new PlainAbility();
        }

        @Bean
        DefaultImplementationDefinition everywhere(@Qualifier("special") Order special) {
            return DefaultImplementationDefinition.of(special);
        }
    }

    /** For the same reason it has to be found before the definition creates it. */
    @Test
    public void testADefinitionMayReferToAnAbilityThatIsCreatedLazily() {
        withoutDefault.withUserConfiguration(AbilityWithADefinition.class)
                .withInitializer(context -> context.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor())).run(context -> {
                    assertNull(context.getStartupFailure());
                    assertEquals(2, extensionContext(context).catalog().abilities().size());
                    assertEquals(List.of("default create", "special cancel"), order(context, "fresh"));
                });
    }

    @Configuration
    static class DeclaredByMethod {
        @Bean
        @DefaultImplementation
        Order special() {
            return new UnmarkedOrder();
        }
    }

    @Configuration
    static class DeclaredByScopedMethod {
        @Bean
        @DefaultImplementation
        @Scope(value = "prototype", proxyMode = ScopedProxyMode.INTERFACES)
        Order special() {
            return new UnmarkedOrder();
        }
    }

    @Configuration
    static class DeclaredByTheInterfaceOfAProxy {
        @Bean
        RemoteOrder remote() {
            return (RemoteOrder) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{RemoteOrder.class},
                    (proxy, method, args) -> method.getName().equals("cancel") ? "special cancel" : "default create");
        }
    }

    /** The class behind the proxy has nothing to do with orders. */
    @Configuration
    static class DeclaredByMethodThatAddsTheInterface {
        @Bean
        @DefaultImplementation
        Order special() {
            ProxyFactory factory = new ProxyFactory((Runnable) () -> {
            });
            factory.addAdvice(new DelegatingIntroductionInterceptor(new UnmarkedOrder()));
            return (Order) factory.getProxy();
        }
    }

    @Test
    public void testTheDefaultImplementationMayBeDeclaredInManyWays() {
        for (Class<?> declaration : List.of(UnmarkedOrder.class, FallbackOrder.class, DeclaredByMethod.class, DeclaredByScopedMethod.class,
                DeclaredByTheInterfaceOfAProxy.class, DeclaredByMethodThatAddsTheInterface.class)) {
            withoutDefault.withUserConfiguration(declaration).run(context -> {
                assertNull(context.getStartupFailure(), declaration.getSimpleName());
                assertEquals(List.of("default create", "special cancel"), order(context, "fresh"), declaration.getSimpleName());
                assertEquals(List.of("retail create", "default cancel"), order(context, "retail"), declaration.getSimpleName());
            });
        }
    }

    @Configuration
    static class AbilityDeclaredByMethod {
        @Bean
        @DefaultImplementation
        SpecialAbility special() {
            return new SpecialAbility();
        }
    }

    @Configuration
    static class AbilityDeclaredByScopedMethod {
        @Bean
        @DefaultImplementation
        @Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS)
        SpecialAbility special() {
            return new SpecialAbility();
        }
    }

    @Configuration
    static class PlainAbilityDeclaredByMethod {
        @Bean
        @DefaultImplementation
        PlainAbility special() {
            return new PlainAbility();
        }
    }

    @Configuration
    static class AbilityDeclaredByOverridingMethod extends AbilityDeclaredByMethod {
        @Bean
        @Override
        SpecialAbility special() {
            return super.special();
        }
    }

    @Configuration
    static class ScopedAbility {
        @Bean
        @Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS)
        PlainAbility special() {
            return new PlainAbility();
        }
    }

    /** What is left of a scoped bean that has been replaced says nothing about its successor. */
    @Configuration
    @Import(ScopedAbility.class)
    static class AbilityDeclaredInsteadOfAScopedOne extends AbilityDeclaredByMethod {
    }

    /** An application context does not tell how its beans are defined. */
    @Configuration
    static class AbilityDeclaredWithAnOwnContext extends AbilityDeclaredByMethod {
        @Bean
        ExtensionContext<?> ownExtensionContext(ApplicationContext context, EasyExtensionConfigurationProperties properties) {
            return new DeferredExtensionContext<>(context, properties);
        }
    }

    /** It says so itself, so it needs no warning, and a second default implementation is an error as always. */
    @Test
    public void testAnAbilityThatABeanMethodDeclaresAsTheDefaultIsBoth() {
        for (Class<?> declaration : List.of(AbilityDeclaredByMethod.class, AbilityDeclaredByScopedMethod.class, PlainAbilityDeclaredByMethod.class,
                AbilityDeclaredByOverridingMethod.class, AbilityDeclaredInsteadOfAScopedOne.class, AbilityDeclaredWithAnOwnContext.class)) {
            List<String> warnings = warnings(() -> withoutDefault.withAllowBeanDefinitionOverriding(true).withUserConfiguration(declaration).run(context -> {
                assertNull(context.getStartupFailure(), declaration.getSimpleName());
                assertEquals(List.of("default create", "special cancel"), order(context, "fresh"), declaration.getSimpleName());
                assertEquals(2, extensionContext(context).catalog().abilities().size(), declaration.getSimpleName());
            }));
            assertEquals(List.of(answersForAll(FreshBusiness.class, NoticeByMail.class, Notice.class)), warnings, declaration.getSimpleName());
            String message = refused(runner.withAllowBeanDefinitionOverriding(true).withUserConfiguration(declaration));
            assertTrue(message.startsWith("extension point [" + Order.class.getName() + "] has more than one default implementation: ["), message);
        }
    }
}
