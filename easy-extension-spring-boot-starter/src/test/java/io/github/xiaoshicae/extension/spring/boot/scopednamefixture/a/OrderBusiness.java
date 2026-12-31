package io.github.xiaoshicae.extension.spring.boot.scopednamefixture.a;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;

@Business(code = "biz.order.a")
@Scope(value = "refreshable", proxyMode = ScopedProxyMode.TARGET_CLASS)
public class OrderBusiness implements Matcher<String> {
    @Override
    public boolean match(String param) {
        return false;
    }
}
