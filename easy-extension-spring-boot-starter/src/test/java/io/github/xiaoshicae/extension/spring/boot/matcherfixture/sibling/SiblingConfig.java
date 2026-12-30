package io.github.xiaoshicae.extension.spring.boot.matcherfixture.sibling;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.web.MatcherParamResolver;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** HTTP requests and messages have parameters of their own; only the business for messages mounts an ability that needs one. */
@Configuration
@AutoConfigurationPackage
public class SiblingConfig {
    public abstract static class BaseParam {
        final String code;

        BaseParam(String code) {
            this.code = code;
        }
    }

    public static class HttpParam extends BaseParam {
        public HttpParam(String code) {
            super(code);
        }
    }

    public static class MessageParam extends BaseParam {
        public MessageParam(String code) {
            super(code);
        }
    }

    @ExtensionPoint
    public interface Channel {
        String channel();
    }

    @DefaultImplementation
    public static class DefaultChannel implements Channel {
        @Override
        public String channel() {
            return "default";
        }
    }

    @Ability(code = "ability.message")
    public static class MessageAbility implements Matcher<MessageParam>, Channel {
        @Override
        public boolean match(MessageParam param) {
            return true;
        }

        @Override
        public String channel() {
            return "message";
        }
    }

    @Business(code = "biz.web")
    public static class Web implements Matcher<BaseParam> {
        @Override
        public boolean match(BaseParam param) {
            return "web".equals(param.code);
        }
    }

    @Business(code = "biz.message", abilities = MessageAbility.class)
    public static class Message implements Matcher<BaseParam> {
        @Override
        public boolean match(BaseParam param) {
            return "message".equals(param.code);
        }
    }

    @Bean
    MatcherParamResolver<HttpParam> resolver() {
        return request -> new HttpParam("web");
    }
}
