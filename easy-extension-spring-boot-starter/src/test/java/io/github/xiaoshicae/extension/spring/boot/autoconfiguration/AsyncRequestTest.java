package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.spring.boot.asyncfixture.AsyncApplication;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The result of an asynchronous request comes back to Spring MVC in a dispatch of its own. That is still the same request:
 * it has one business and one set of abilities, whatever the resolver and the matchers would say by then.
 */
public class AsyncRequestTest {

    @Test
    public void testARequestIsResolvedOnceHoweverItIsAnswered() throws Exception {
        try (RunningApplication app = RunningApplication.start(AsyncApplication.class)) {
            for (String endpoint : List.of("/sync", "/callable", "/deferred", "/timeout")) {
                assertEquals("200 30% and 30%", get(app, endpoint), endpoint);
                assertEquals(1, AsyncApplication.MATCHES.get(), endpoint);
            }
            assertEquals("200 30% and sent", get(app, "/events"));
            assertEquals(1, AsyncApplication.MATCHES.get());
        }
    }

    /** A forward is resolved on its own, it leads to another address. Its result comes back to that address. */
    @Test
    public void testTheResultOfAForwardedRequestKeepsTheBusinessOfTheForward() throws Exception {
        try (RunningApplication app = RunningApplication.start(AsyncApplication.class)) {
            assertEquals("200 10% and 10%", get(app, "/forward"));
            assertEquals(2, AsyncApplication.MATCHES.get());
        }
    }

    private static String get(RunningApplication app, String endpoint) throws Exception {
        AsyncApplication.MATCHES.set(0);
        AsyncApplication.PROMOTION.set(true);
        return app.get(endpoint, "X-Tenant", "retail");
    }
}
