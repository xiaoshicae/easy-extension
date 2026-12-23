package io.github.xiaoshicae.extension.spring.boot.samenamefixture.b;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

@Business(code = "biz.order.b")
public class OrderBusiness implements Matcher<String> {
    @Override
    public boolean match(String param) {
        return false;
    }
}
