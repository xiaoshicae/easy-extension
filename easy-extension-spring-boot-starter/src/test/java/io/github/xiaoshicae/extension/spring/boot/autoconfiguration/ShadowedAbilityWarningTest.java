package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.DefaultPay;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.DefaultShip;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.FastShipAbility;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Param;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Pay;
import io.github.xiaoshicae.extension.spring.boot.autoconfiguration.fixture.Domain.Ship;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An ability that the business hides by coming first is reported at startup. Tested here because core has no logging
 * backend on its test class path.
 */
public class ShadowedAbilityWarningTest {

    /** The warnings logged while a context with this one business is built. */
    private static List<String> warnings(BusinessDefinition<Param> business) {
        Logger logger = (Logger) LoggerFactory.getLogger("io.github.xiaoshicae.extension.core.internal.Assembler");
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            ExtensionContext.<Param>builder()
                    .extensionPoint(Pay.class, Ship.class)
                    .defaultImplementation(new DefaultPay())
                    .defaultImplementation(new DefaultShip())
                    .ability(new FastShipAbility())
                    .business(business)
                    .build();
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static BusinessDefinition<Param> shipping() {
        return BusinessDefinition.of("biz.shipping", param -> true, (Ship) () -> "own-ship");
    }

    @Test
    public void testAnAbilityHiddenByTheImplicitOrderIsReported() {
        List<String> warnings = warnings(shipping().ability("ability.fast-ship"));

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("business [biz.shipping] implements [" + Ship.class.getName()
                + "] itself and comes before ability [ability.fast-ship]"), warnings.get(0));
    }

    @Test
    public void testAnExplicitOrderIsNotReported() {
        assertEquals(List.of(), warnings(shipping().self().ability("ability.fast-ship")));
        assertEquals(List.of(), warnings(shipping().ability("ability.fast-ship").self()));
    }

    @Test
    public void testAnAbilityForAnotherExtensionPointIsNotReported() {
        assertEquals(List.of(), warnings(BusinessDefinition.<Param>of("biz.paying", param -> true, (Pay) () -> "own-pay")
                .ability("ability.fast-ship")));
    }
}
