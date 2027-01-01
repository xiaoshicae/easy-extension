package io.github.xiaoshicae.extension.spring.boot.interfacefixture;

import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionScan;
import org.springframework.context.annotation.Configuration;

/** A business that matches on an interface. */
@Configuration
@ExtensionScan
public class InterfaceParamConfig {

    public interface HasTenant {
        String tenant();
    }

    @Business(code = "biz.tenant")
    public static class TenantBusiness implements Matcher<HasTenant> {
        @Override
        public boolean match(HasTenant param) {
            return "known".equals(param.tenant());
        }
    }
}
