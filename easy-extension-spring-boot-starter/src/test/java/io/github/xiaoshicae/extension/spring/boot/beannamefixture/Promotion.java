package io.github.xiaoshicae.extension.spring.boot.beannamefixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

@Business(code = "biz.promotion")
public class Promotion implements Matcher<String>, Freight {
    @Override
    public boolean match(String code) {
        return "promotion".equals(code);
    }

    @Override
    public int cents() {
        return 0;
    }
}
