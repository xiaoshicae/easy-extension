package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.DefaultPay;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.OrderService;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Pay;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.RetailBusiness;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Ship;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.DomainConfig;
import io.github.xiaoshicae.extension.spring.boot.minimalfixture.MinimalConfig.Greeting;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Scope;
import org.springframework.core.NestedExceptionUtils;

import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * There is one way to inject an extension point, whether it is one or a list: {@code @ExtensionInject}. Anything else fails
 * the startup. What asks for beans on purpose, or cannot have the annotation, must not be refused: the application would not
 * start any more.
 */
public class MissingExtensionInjectTest {
    private static final String QUALIFIED = "domain.RetailBusiness";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(DomainConfig.class)
            .withBean(Greeting.class, () -> () -> "hello");

    private static void assertRefused(Class<?> type, String where, String what, Throwable failure) {
        assertNotNull(failure, type.getSimpleName());
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(failure);
        assertInstanceOf(BeanCreationException.class, cause);
        assertEquals(where + " of [" + type.getName() + "]: " + what, cause.getMessage());
    }

    private void assertDoesNotStart(Class<?> type, String where, String what) {
        runner.withUserConfiguration(type).run(context -> assertRefused(type, where, what, context.getStartupFailure()));
    }

    private void assertStarts(Consumer<AssertableApplicationContext> check, Class<?>... types) {
        runner.withUserConfiguration(types).run(context -> {
            assertNull(context.getStartupFailure());
            check.accept(context);
        });
    }

    private static String one(Class<?> point) {
        return "inject the extension point [" + point.getName() + "] with @ExtensionInject. "
                + "If one particular bean is meant, e.g. the one that an implementation builds on, ask for its class or add a @Qualifier.";
    }

    private static String several(Class<?> point) {
        String name = point.getSimpleName();
        return "inject the extension point [" + point.getName() + "] with @ExtensionInject. A List<" + name + "> then has the "
                + "implementations that answer the current request. Without the annotation it would have the beans of all businesses; "
                + "if these are meant, use a Map<String, " + name + ">.";
    }

    static class OneInAField {
        @Autowired
        Pay pay;
    }

    static class OneForAConstructor {
        OneForAConstructor(DefaultPay other, Pay pay) {
        }
    }

    static class OneForAMethod {
        @Autowired
        void prepare(Pay pay) {
        }
    }

    static class OneAsAResource {
        @Resource
        Pay pay;
    }

    static class OneLater {
        @Autowired
        @Lazy
        Pay pay;
    }

    static class OneIfThereIsAny {
        @Autowired(required = false)
        Pay pay;
    }

    @Configuration
    static class OneForABean {
        @ExtensionInject
        Pay annotated;

        /** The qualifier is for the bean that the method creates, not for what it needs. */
        @Bean
        @Channel(QUALIFIED)
        Object service(Pay pay) {
            return pay.toString();
        }
    }

    @Test
    public void testOneHasToBeAnnotated() {
        assertDoesNotStart(OneInAField.class, "field 'pay'", one(Pay.class));
        assertDoesNotStart(OneForAConstructor.class, "constructor parameter 1", one(Pay.class));
        assertDoesNotStart(OneForAMethod.class, "method 'prepare' parameter 0", one(Pay.class));
        assertDoesNotStart(OneAsAResource.class, "field 'pay'", one(Pay.class));
        assertDoesNotStart(OneLater.class, "field 'pay'", one(Pay.class));
        assertDoesNotStart(OneIfThereIsAny.class, "field 'pay'", one(Pay.class));
        assertDoesNotStart(OneForABean.class, "method 'service' parameter 0", one(Pay.class));
    }

    static class SeveralInAField {
        @Autowired
        List<Pay> pays;
    }

    static class SeveralForAConstructor {
        SeveralForAConstructor(List<? extends Pay> pays) {
        }
    }

    static class SeveralAsASet {
        @Autowired
        Set<Pay> pays;
    }

    static class SeveralAsACollection {
        @Autowired
        Collection<Pay> pays;
    }

    static class SeveralAsAnArray {
        @Autowired
        Pay[] pays;
    }

    /** Spring fills all of them with the beans of the type. */
    @Test
    public void testSeveralHaveToBeAnnotated() {
        assertDoesNotStart(SeveralInAField.class, "field 'pays'", several(Pay.class));
        assertDoesNotStart(SeveralForAConstructor.class, "constructor parameter 0", several(Pay.class));
        assertDoesNotStart(SeveralAsASet.class, "field 'pays'", several(Pay.class));
        assertDoesNotStart(SeveralAsACollection.class, "field 'pays'", several(Pay.class));
        assertDoesNotStart(SeveralAsAnArray.class, "field 'pays'", several(Pay.class));
    }

    @Scope("prototype")
    static class Prototype {
        @Autowired
        Pay pay;
    }

    /** It is the injection that is refused, and for such a bean that is not part of the startup. */
    @Test
    public void testABeanThatIsCreatedLaterFailsThen() {
        assertStarts(context -> {
            for (int i = 0; i < 2; i++) {
                assertRefused(Prototype.class, "field 'pay'", one(Pay.class),
                        assertThrows(BeanCreationException.class, () -> context.getBean(Prototype.class)));
            }
        }, Prototype.class);
    }

    static class SeveralConstructors {
        @Autowired(required = false)
        SeveralConstructors(Pay pay) {
        }

        SeveralConstructors() {
        }
    }

    /** A {@code @Configuration} does not allow two methods of the same name, other classes do. */
    static class OverloadedMethods {
        @Bean
        Object service(Pay pay) {
            return "with the extension point";
        }

        @Bean
        Object service() {
            return "without it";
        }
    }

    /** Like Hibernate with an entity listener: if Spring cannot create it, Hibernate does, and its fields stay {@code null}. */
    static class GoesOnWithout {
        GoesOnWithout(AutowireCapableBeanFactory factory) {
            assertThrows(BeanCreationException.class, () -> factory.createBean(OneInAField.class));
        }
    }

    /** Where Spring can choose, it skips what cannot be satisfied. The application would start, but without the extension point. */
    @Test
    public void testTheApplicationDoesNotStartWithoutIt() {
        assertDoesNotStart(SeveralConstructors.class, "constructor parameter 0", one(Pay.class));
        assertDoesNotStart(OverloadedMethods.class, "method 'service' parameter 0", one(Pay.class));
        runner.withUserConfiguration(GoesOnWithout.class).run(context ->
                assertRefused(OneInAField.class, "field 'pay'", one(Pay.class), context.getStartupFailure()));
    }

    /** As it should be. */
    static class Annotated {
        @ExtensionInject
        Pay field;
        @ExtensionInject
        List<Pay> list;
        @Autowired
        @ExtensionInject
        List<Pay> both;

        Annotated(@ExtensionInject Ship ship, @ExtensionInject List<Ship> ships, @ExtensionInject Optional<Ship> optional) {
        }
    }

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @interface Channel {
        String value();
    }

    @Channel(QUALIFIED)
    @Retention(RetentionPolicy.RUNTIME)
    @interface Retail {
    }

    /** Whoever says which bean is meant, or looks at the beans of the container, does not mean the extension point. */
    static class AsksForBeans {
        @Autowired
        DefaultPay itsClass;
        @Autowired
        @Qualifier(QUALIFIED)
        Pay qualified;
        @Autowired
        @Channel(QUALIFIED)
        Pay ownQualifier;
        @Autowired
        @Retail
        Pay composedQualifier;
        @Value("#{@'" + QUALIFIED + "'}")
        Pay expression;
        @Resource(name = QUALIFIED)
        Pay name;
        @Resource(type = RetailBusiness.class)
        Pay type;
        @Autowired
        Map<String, Pay> byName;
        Pay bySetter;
        Pay byComposedSetter;

        AsksForBeans(@Qualifier(QUALIFIED) List<Pay> qualified, ObjectProvider<Pay> provider, Optional<Pay> optional) {
            assertEquals(1, qualified.size());
        }

        @Autowired
        @Qualifier(QUALIFIED)
        void setBySetter(Pay bySetter) {
            this.bySetter = bySetter;
        }

        @Autowired
        @Retail
        void setByComposedSetter(Pay byComposedSetter) {
            this.byComposedSetter = byComposedSetter;
        }
    }

    @Configuration
    static class NoExtensionPoints {
        /** An extension point outside of the scanned packages is an interface like any other. */
        @Bean
        Object services(Greeting greeting, List<Greeting> greetings, List<DefaultPay> classes, DomainConfig config, @Qualifier("words") List<?> words,
                        @Qualifier("words") @SuppressWarnings("rawtypes") List raw) {
            return greeting.hello();
        }

        @Bean
        List<String> words() {
            return List.of();
        }
    }

    @Test
    public void testWhatAsksForBeansIsNotRefused() {
        assertStarts(context -> {
            AsksForBeans beans = context.getBean(AsksForBeans.class);
            RetailBusiness retail = context.getBean(RetailBusiness.class);
            Stream.of(beans.qualified, beans.ownQualifier, beans.composedQualifier, beans.expression, beans.name, beans.type, beans.bySetter,
                    beans.byComposedSetter).forEach(injected -> assertSame(retail, injected));
            assertTrue(beans.byName.containsValue(retail), beans.byName.toString());
        }, Annotated.class, AsksForBeans.class, NoExtensionPoints.class);
    }

    interface Missing {
    }

    static class OptionalDependency {
        @Autowired(required = false)
        UnaryOperator<Missing> customizer;
        @Autowired
        @Lazy
        List<Missing> later;
    }

    /** Loads {@link OptionalDependency} as if {@link Missing} were not on the class path. */
    static class WithoutMissing extends ClassLoader {
        WithoutMissing() {
            super(MissingExtensionInjectTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(Missing.class.getName())) {
                throw new ClassNotFoundException(name);
            }
            return name.equals(OptionalDependency.class.getName()) && findLoadedClass(name) == null ? define(name) : super.loadClass(name, resolve);
        }

        private Class<?> define(String name) throws ClassNotFoundException {
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
                byte[] bytes = in.readAllBytes();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    /** Spring does not look at the type argument either, as long as there is no such bean, or nobody uses it. */
    @Test
    public void testWhatIsNoExtensionPointIsNotLookedInto() throws Exception {
        Class<?> type = new WithoutMissing().loadClass(OptionalDependency.class.getName());
        assertThrows(TypeNotPresentException.class, () -> type.getDeclaredField("customizer").getGenericType());
        assertStarts(context -> assertNotNull(context.getBean(type)), type);
    }

    static class PayList extends ArrayList<Pay> {
    }

    /** Lists that are beans themselves. */
    @Configuration
    static class OwnLists {
        @Bean
        PayList payList() {
            return new PayList();
        }

        @Bean
        List<Pay> chosen(RetailBusiness retail) {
            return List.of(retail);
        }
    }

    static class AsksForLists {
        @Autowired
        PayList itsClass;
        @Autowired
        List<Pay> chosen;
    }

    /** The bean with this name is a list of something else. */
    static class AsksForAnotherList {
        @Autowired
        List<Ship> chosen;
    }

    @Test
    public void testAListThatIsABeanIsNotRefused() {
        assertStarts(context -> {
            AsksForLists lists = context.getBean(AsksForLists.class);
            assertSame(context.getBean(PayList.class), lists.itsClass);
            assertEquals(List.of(context.getBean(RetailBusiness.class)), lists.chosen);
        }, OwnLists.class, AsksForLists.class);
        runner.withUserConfiguration(OwnLists.class, AsksForAnotherList.class).run(context ->
                assertRefused(AsksForAnotherList.class, "field 'chosen'", several(Ship.class), context.getStartupFailure()));
        runner.withUserConfiguration(OwnLists.class, SeveralInAField.class).run(context ->
                assertRefused(SeveralInAField.class, "field 'pays'", several(Pay.class), context.getStartupFailure()));
    }

    /** A superclass that does not know what it is for. With the annotation, it would only be for extension points. */
    abstract static class Handler<T> {
        @Autowired
        T handled;
        @Autowired
        List<T> all;
    }

    static class PayHandler extends Handler<Pay> {
    }

    static class ServiceHandler extends Handler<OrderService> {
    }

    /** With the annotation, it would only be for the extension point itself. {@code List<? extends T>} is what Kotlin makes of a {@code List<T>}. */
    abstract static class PayCheck<T extends Pay> {
        @Autowired
        T checked;
        @Autowired
        List<? extends T> all;
        @Autowired
        T[] array;
    }

    static class AnyPayCheck extends PayCheck<Pay> {
    }

    static class RetailCheck extends PayCheck<RetailBusiness> {
    }

    @Test
    public void testAGenericSuperclassIsNotRefused() {
        assertStarts(context -> {
            assertSame(context.getBean(Pay.class), context.getBean(PayHandler.class).handled);
            assertSame(context.getBean(OrderService.class), context.getBean(ServiceHandler.class).handled);
            assertEquals(List.copyOf(context.getBeansOfType(Pay.class).values()), context.getBean(PayHandler.class).all);
            assertSame(context.getBean(Pay.class), context.getBean(AnyPayCheck.class).checked);
            assertSame(context.getBean(RetailBusiness.class), context.getBean(RetailCheck.class).checked);
        }, PayHandler.class, ServiceHandler.class, AnyPayCheck.class, RetailCheck.class);
    }

    /** What Lombok's {@code @RequiredArgsConstructor} makes of annotated fields, and of one where the annotation is missing. */
    static class RequiredArgs {
        @ExtensionInject
        private final Pay one;
        @ExtensionInject
        private final List<Pay> all;

        RequiredArgs(Pay one, List<Pay> all) {
            this.one = one;
            this.all = all;
        }
    }

    static class PassesItOn extends RequiredArgs {
        PassesItOn(Pay one, List<Pay> all) {
            super(one, all);
        }
    }

    static class RequiredArgsWithoutAnnotation {
        @ExtensionInject
        private final Ship one;
        private final List<Ship> all;

        RequiredArgsWithoutAnnotation(Ship one, List<Ship> all) {
            this.one = one;
            this.all = all;
        }
    }

    @Test
    public void testTheParameterForAnAnnotatedFieldIsNotRefused() {
        for (Class<? extends RequiredArgs> type : List.of(RequiredArgs.class, PassesItOn.class)) {
            assertStarts(context -> {
                RequiredArgs bean = context.getBean(type);
                assertSame(context.getBean(Pay.class), bean.one);
                assertEquals("ExtensionProxyList[" + Pay.class.getName() + "]", bean.all.toString());
            }, type);
        }
        assertDoesNotStart(RequiredArgsWithoutAnnotation.class, "constructor parameter 1", several(Ship.class));
    }
}
