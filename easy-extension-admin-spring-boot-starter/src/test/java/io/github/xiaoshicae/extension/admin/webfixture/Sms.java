package io.github.xiaoshicae.extension.admin.webfixture;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;

@Ability(code = "ability.sms")
public class Sms implements Matcher<String>, Channel {
    @Override
    public boolean match(String tenant) {
        return true;
    }

    @Override
    public String channel() {
        return "sms";
    }
}
