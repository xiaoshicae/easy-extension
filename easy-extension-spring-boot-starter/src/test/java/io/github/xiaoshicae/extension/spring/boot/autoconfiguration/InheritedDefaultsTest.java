package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.Resolution;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.DeferredExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionConfigurationProperties;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.scanner.ExtensionPointHolder;
import io.github.xiaoshicae.extension.spring.boot.declarationfixture.Declarations.*;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.Notice;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.NoticeByMail;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.support.DelegatingIntroductionInterceptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.ArrayList;
import java.util.List;

import static io.github.xiaoshicae.extension.spring.boot.autoconfiguration.InheritedDefaultWarning.answersForAll;
import static io.github.xiaoshicae.extension.spring.boot.autoconfiguration.InheritedDefaultWarning.warnings;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Who answers for the businesses that do not implement an extension point, if a business inherits
 * {@code @DefaultImplementation}: a class that is only the default, or else the business, as in earlier versions. Nothing may
 * get lost without a message: an extension point whose methods all return void then does nothing, and nobody notices.
 */
public class InheritedDefaultsTest {

    /** With the extension points {@code Pay}, {@code Refund}, which extends it, {@code Notice} and {@code Audit}. */
    private static ExtensionContext<String> contextOf(Object... beans) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        List.of(Pay.class, Refund.class, Notice.class, Audit.class)
                .forEach(point -> factory.addBean(point.getName(), new ExtensionPointHolder(point)));
        List.of(beans).forEach(bean -> factory.addBean(bean.toString(), bean));
        EasyExtensionConfigurationProperties properties = new EasyExtensionConfigurationProperties();
        properties.setAllowUnknownBusiness(true);
        DeferredExtensionContext<String> context = new DeferredExtensionContext<>(factory, properties);
        context.afterSingletonsInstantiated();
        return context;
    }

    private static List<String> sent(ExtensionContext<String> context, String code) {
        List<String> sent = new ArrayList<>();
        context.resolve(code).first(Notice.class).send(sent);
        return sent;
    }

    /** The classes of the default implementations of {@code Pay} and of {@code Refund}. */
    private static List<Class<?>> defaultsAmong(Object... beans) {
        Resolution nobody = contextOf(beans).resolve("nobody");
        return List.of(nobody.first(Pay.class).getClass(), nobody.first(Refund.class).getClass());
    }

    /** A default of the one is none that was written for the other, neither for the parent nor for the extension point that extends it. */
    @Test
    public void testABusinessOnlyGivesWayToADefaultOfTheSameExtensionPoint() {
        List<String> warnings = warnings(() -> {
            assertEquals(List.of(DefaultPay.class, RefundBusiness.class), defaultsAmong(new DefaultPay(), new RefundBusiness()));
            assertEquals(List.of(PayBusiness.class, DefaultRefund.class), defaultsAmong(new PayBusiness(), new DefaultRefund()));
            assertEquals(List.of(DefaultPay.class, PayAndRefundBusiness.class), defaultsAmong(new DefaultPay(), new PayAndRefundBusiness()));
        });
        assertEquals(List.of(answersForAll(RefundBusiness.class, DefaultRefund.class, Refund.class),
                answersForAll(PayBusiness.class, DefaultPay.class, Pay.class),
                answersForAll(PayAndRefundBusiness.class, DefaultPay.class, Refund.class)), warnings);

        assertEquals(List.of(), warnings(() -> {
            assertEquals(List.of(DefaultPay.class, DefaultRefund.class),
                    defaultsAmong(new RefundBusiness(), new PayBusiness(), new DefaultRefund(), new DefaultPay()));
            assertEquals(List.of(DefaultRefund.class, DefaultRefund.class), defaultsAmong(new DefaultRefund(), new PayAndRefundBusiness()));
        }));
    }

    @Test
    public void testBusinessesAnswerForTheOthersEachWhereItInheritsTheDefault() {
        assertEquals(List.of(answersForAll(RefundBusiness.class, DefaultRefund.class, Pay.class, Refund.class)),
                warnings(() -> assertEquals(List.of(RefundBusiness.class, RefundBusiness.class), defaultsAmong(new RefundBusiness()))));
        assertEquals(List.of(answersForAll(RefundBusiness.class, DefaultRefund.class, Refund.class), answersForAll(PayBusiness.class, DefaultPay.class, Pay.class)),
                warnings(() -> assertEquals(List.of(PayBusiness.class, RefundBusiness.class), defaultsAmong(new RefundBusiness(), new PayBusiness()))));
    }

    /** What it implements besides is only its own: the others have no notice, and no warning is needed. */
    @Test
    public void testABusinessThatGivesWayAnswersForNobodyElse() {
        assertEquals(List.of(), warnings(() -> {
            ExtensionContext<String> context = contextOf(new DefaultPay(), new PayBusinessWithANotice());
            assertEquals(List.of("own"), sent(context, "own notice"));
            assertEquals(List.of(), sent(context, "nobody"));
            assertEquals(DefaultPay.class, context.resolve("nobody").first(Pay.class).getClass());
        }));
    }

    private static void assertDefaultIsMissing(Class<?> point, Class<?> parent, Object business, Object... others) {
        List<Object> beans = new ArrayList<>(List.of(others));
        beans.add(business);
        // nor a warning that somebody answers for all the others: the application does not start
        assertEquals(List.of(), warnings(() -> {
            RegistrationException e = assertThrows(RegistrationException.class, () -> contextOf(beans.toArray()));
            assertEquals("extension point [" + point.getName() + "] has no default implementation: add a @DefaultImplementation class for it (["
                    + business.getClass().getName() + "] inherits the annotation from [" + parent.getName() + "], but is a business or an ability)", e.getMessage());
        }));
    }

    /** Without an error the others would have no notice any more, as soon as the business implements another extension point. */
    @Test
    public void testWhatABusinessInheritsTheDefaultOfNeedsOneOfItsOwn() {
        assertDefaultIsMissing(Notice.class, NoticeByMail.class, new MailingBusinessWithAPayment(), new DefaultPay());
        assertDefaultIsMissing(Notice.class, NoticeByMail.class, new MailingBusinessWithARemotePayment(), new DefaultPay());
        assertDefaultIsMissing(Notice.class, NoticeByMail.class, new MailingBusinessWithAPayment(), new DefaultPay(), new MailingBusiness());

        DefaultImplementationDefinition letter = DefaultImplementationDefinition.of((Notice) sent -> sent.add("letter"));
        assertDefaultIsMissing(Pay.class, RemotePay.class, new MailingBusinessWithARemotePayment(), letter);
        ExtensionContext<String> context = contextOf(new DefaultPay(), new MailingBusinessWithAPayment(), letter);
        assertEquals(List.of("letter"), sent(context, "nobody"));
        assertEquals(List.of("mail"), sent(context, "own payment"));
    }

    /** A class without an annotation of its own is what its superclass is: also the default of what it adds to that. */
    @Test
    public void testAClassBetweenTheBusinessAndTheDefaultIsADefaultAsWell() {
        assertEquals(List.of(answersForAll(AuditedBusiness.class, AuditedMail.class, Notice.class, Audit.class)), warnings(() ->
                assertEquals(AuditedBusiness.class, contextOf(new AuditedBusiness()).resolve("nobody").first(Audit.class).getClass())));

        Object letter = DefaultImplementationDefinition.of((Notice) sent -> sent.add("letter"));
        assertDefaultIsMissing(Audit.class, AuditedMail.class, new AuditedBusiness(), letter);
        Audit audit = new Audit() {
        };
        assertEquals(List.of(), warnings(() -> assertSame(audit,
                contextOf(new AuditedBusiness(), letter, DefaultImplementationDefinition.of(audit)).resolve("nobody").first(Audit.class))));
    }

    @Test
    public void testADefinitionIsADefaultImplementationLikeAnyOther() {
        assertEquals(List.of(), warnings(() -> {
            assertEquals(List.of(DefaultRefund.class, DefaultRefund.class),
                    defaultsAmong(new RefundBusiness(), DefaultImplementationDefinition.of(new DefaultRefund())));
            assertEquals(DefaultRefund.class,
                    defaultsAmong(new PayBusiness(), DefaultImplementationDefinition.of(new DefaultRefund()).forPoints(Pay.class)).get(0));
            assertEquals(List.of(DefaultRefund.class, DefaultRefund.class),
                    defaultsAmong(new PayBusiness(), DefaultImplementationDefinition.of(new DefaultRefund()).forPoints(Pay.class, Refund.class)));
        }));
        List<String> warnings = warnings(() -> assertEquals(List.of(DefaultRefund.class, RefundBusiness.class),
                defaultsAmong(new RefundBusiness(), DefaultImplementationDefinition.of(new DefaultRefund()).forPoints(Pay.class))));
        assertEquals(List.of(answersForAll(RefundBusiness.class, DefaultRefund.class, Refund.class)), warnings);
    }

    /** As an aspect does with {@code @DeclareParents}. */
    private static Object proxyThatAdds(Object added, Object bean) {
        ProxyFactory factory = new ProxyFactory(bean);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new DelegatingIntroductionInterceptor(added));
        return factory.getProxy();
    }

    /** As always: a class with the annotation is only the default of what it implements itself, any other bean also of what its proxy adds. */
    @Test
    public void testAProxyMayAddAnExtensionPoint() {
        Notice added = sent -> sent.add("added");
        assertEquals(List.of(answersForAll(MailingBusiness.class, NoticeByMail.class, Notice.class)), warnings(() ->
                assertEquals(List.of("mail"), sent(contextOf(proxyThatAdds(added, new DefaultPay()), new MailingBusiness()), "nobody"))));
        assertEquals(List.of(answersForAll(PayBusiness.class, DefaultPay.class, Pay.class, Notice.class)), warnings(() ->
                assertEquals(List.of("added"), sent(contextOf(proxyThatAdds(added, new PayBusiness())), "nobody"))));

        Object business = proxyThatAdds(new DefaultRefund(), new PayBusiness());
        assertEquals(List.of(answersForAll(PayBusiness.class, DefaultPay.class, Refund.class)), warnings(() ->
                assertEquals(List.of(DefaultPay.class, business.getClass()), defaultsAmong(new DefaultPay(), business))));
    }
}
