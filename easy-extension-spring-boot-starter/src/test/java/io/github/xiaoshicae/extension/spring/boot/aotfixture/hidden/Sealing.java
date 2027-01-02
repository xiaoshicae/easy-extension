package io.github.xiaoshicae.extension.spring.boot.aotfixture.hidden;

import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.annotation.ExtensionInject;
import org.springframework.stereotype.Component;

/** Uses an extension point that only this package can name: the code that is generated for it has to be in here, too. */
@Component
public class Sealing {
    @ExtensionInject
    private Seals.Seal seal;

    public String seal() {
        return seal.seal();
    }
}

class Seals {

    @ExtensionPoint
    public interface Seal {
        String seal();
    }

    @DefaultImplementation
    static class Wax implements Seal {
        @Override
        public String seal() {
            return "sealed with wax";
        }
    }
}
