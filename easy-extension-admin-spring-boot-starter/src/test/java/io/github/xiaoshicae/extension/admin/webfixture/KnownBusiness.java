package io.github.xiaoshicae.extension.admin.webfixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.Self;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

@Business(code = "biz.known", abilities = {Sms.class, Self.class})
public class KnownBusiness implements Matcher<String>, Notice {
    @Override
    public boolean match(String tenant) {
        return "known".equals(tenant);
    }

    @Override
    public void send() {
    }
}
