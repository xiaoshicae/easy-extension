package io.github.xiaoshicae.extension.admin.webfixture;

import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;

@ExtensionPoint(scenarios = {"login", "order"}, version = 2)
public interface Channel {
    String channel();

    @DefaultImplementation
    class Mail implements Channel {
        @Override
        public String channel() {
            return "mail";
        }
    }
}
