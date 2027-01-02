package io.github.xiaoshicae.extension.spring.boot.declarationfixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.DefaultOrder;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.GiftAbility;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.Notice;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.NoticeByMail;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.Order;
import io.github.xiaoshicae.extension.spring.boot.inheritancefixture.InheritanceConfig.RetailBusiness;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

/** Providers for single tests, which register them by hand: nothing scans this package. */
public class Declarations {

    /** It extends a business to match the same requests, and is none itself. */
    @Ability(code = "ability.retail")
    public static class AbilityOfABusiness extends RetailBusiness {
    }

    /** It extends an ability to change what that does, and is none itself. */
    @Business(code = "biz.gift")
    public static class BusinessOfAnAbility extends GiftAbility {
        @Override
        public boolean match(String code) {
            return "gift only".equals(code);
        }
    }

    @Business(code = "biz.scoped")
    @Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS)
    public static class ScopedBusiness extends DefaultOrder implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "scoped".equals(code);
        }

        @Override
        public String create() {
            return "scoped create";
        }
    }

    /** An ability whose superclass is a default implementation. */
    @Ability(code = "ability.special")
    public static class SpecialAbility extends DefaultOrder implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return false;
        }

        @Override
        public String cancel() {
            return "special cancel";
        }
    }

    /** An ability that has nothing to do with a default implementation. */
    @Ability(code = "ability.plain")
    public static class PlainAbility implements Order, Matcher<String> {
        @Override
        public boolean match(String code) {
            return false;
        }

        @Override
        public String create() {
            return "default create";
        }

        @Override
        public String cancel() {
            return "special cancel";
        }
    }

    /** The annotation has been forgotten. */
    public static class UnmarkedOrder extends DefaultOrder {
        @Override
        public String cancel() {
            return "special cancel";
        }
    }

    /** The annotation has been forgotten. */
    public static class UnmarkedAbility extends GiftAbility {
    }

    /** The annotation has been forgotten. */
    public static class UnmarkedBusiness extends RetailBusiness {
    }

    /** An annotation of the application that carries the one of the framework. */
    @DefaultImplementation
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Fallback {
    }

    @Fallback
    public static class FallbackOrder extends UnmarkedOrder {
    }

    /** A default implementation that extends a business, and is none itself. */
    @DefaultImplementation
    public static class DefaultOfABusiness extends RetailBusiness {
    }

    /** The class of a client that is generated at runtime says nothing, its interface does. */
    @DefaultImplementation
    public interface RemoteOrder extends Order {
    }

    /** It inherits the annotation from nothing but an interface. */
    @Business(code = "biz.remote-order")
    public static class RemoteOrderBusiness implements RemoteOrder, Matcher<String> {
        @Override
        public boolean match(String code) {
            return "remote".equals(code);
        }

        @Override
        public String create() {
            return "remote create";
        }

        @Override
        public String cancel() {
            return "remote cancel";
        }
    }

    @ExtensionPoint
    public interface Pay {
    }

    @ExtensionPoint
    public interface Refund extends Pay {
    }

    @DefaultImplementation
    public static class DefaultPay implements Pay {
    }

    @DefaultImplementation
    public static class DefaultRefund implements Refund {
    }

    @Business(code = "biz.pay")
    public static class PayBusiness extends DefaultPay implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "pay".equals(code);
        }
    }

    @Business(code = "biz.refund")
    public static class RefundBusiness extends DefaultRefund implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "refund".equals(code);
        }
    }

    /** It extends the default of {@code Pay} and implements the extension point that extends it. */
    @Business(code = "biz.pay-and-refund")
    public static class PayAndRefundBusiness extends DefaultPay implements Refund, Matcher<String> {
        @Override
        public boolean match(String code) {
            return "pay and refund".equals(code);
        }
    }

    /** It extends a default implementation, and has a notice of its own. */
    @Business(code = "biz.pay-and-notice")
    public static class PayBusinessWithANotice extends DefaultPay implements Notice, Matcher<String> {
        @Override
        public boolean match(String code) {
            return "own notice".equals(code);
        }

        @Override
        public void send(List<String> sent) {
            sent.add("own");
        }
    }

    /** The only default of the notice is abstract. */
    @Business(code = "biz.mail")
    public static class MailingBusiness extends NoticeByMail implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "mail".equals(code);
        }
    }

    /** It has a payment of its own besides. */
    @Business(code = "biz.mail-and-pay")
    public static class MailingBusinessWithAPayment extends MailingBusiness implements Pay {
        @Override
        public boolean match(String code) {
            return "own payment".equals(code);
        }
    }

    @DefaultImplementation
    public interface RemotePay extends Pay {
    }

    /** It inherits the annotation twice, from its superclass and from the interface. */
    @Business(code = "biz.mail-and-remote-pay")
    public static class MailingBusinessWithARemotePayment extends MailingBusiness implements RemotePay {
        @Override
        public boolean match(String code) {
            return "remote payment".equals(code);
        }
    }

    @ExtensionPoint
    public interface Audit {
    }

    /** It has no annotation of its own. */
    public abstract static class AuditedMail extends NoticeByMail implements Audit {
    }

    @Business(code = "biz.audited")
    public static class AuditedBusiness extends AuditedMail implements Matcher<String> {
        @Override
        public boolean match(String code) {
            return "audited".equals(code);
        }
    }
}
