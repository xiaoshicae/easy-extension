package io.github.xiaoshicae.extension.spring.boot.samenamefixture.a;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

@Business(code = "biz.order.a")
public class OrderBusiness implements Matcher<String> {
    @Override
    public boolean match(String param) {
        return false;
    }
}
