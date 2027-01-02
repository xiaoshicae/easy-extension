package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.spring.boot.serverfixture.ServerApplication;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The binding of requests in a running application: real threads, real asynchronous dispatches, real reuse of threads.
 */
public class RunningServerTest {
    /** All of them answer with the business of the request and the price of its ability, see {@link ServerApplication}. */
    private static final List<String> ENDPOINTS = List.of("/sync", "/nested?other=biz.7", "/callable", "/deferred", "/future",
            "/stream", "/events", "/forward", "/failing", "/functional");

    private static RunningApplication start(String... args) {
        List<String> all = new ArrayList<>(List.of(args));
        all.addAll(List.of("--easy-extension.async-propagation=true", "--easy-extension.session-exclude-path-patterns=/free/**"));
        return RunningApplication.start(ServerApplication.class, all.toArray(String[]::new));
    }

    @Test
    public void testEveryWayToAnswerSeesTheBusinessOfItsRequest() throws Exception {
        try (RunningApplication app = start()) {
            for (String endpoint : ENDPOINTS) {
                assertEquals("200 biz.1/5", app.get(endpoint, "X-Biz", "biz.1"), endpoint);
                assertEquals("200 biz.2/-5", app.get(endpoint, "X-Biz", "biz.2", "X-Negate", "1"), endpoint);
            }
            assertEquals("200 biz.3/5", app.get("/timeout", "X-Biz", "biz.3"));
        }
    }

    @Test
    public void testABindingThatIsNeverClosedEndsWithTheRequest() throws Exception {
        String oneThread = "--server.tomcat.threads.max=1";
        try (RunningApplication app = start(oneThread)) {
            assertTrue(app.get("/free/careless").startsWith("200 http-nio-"));
            assertEquals("200 nothing bound", app.get("/free"));
        }
        // the filter is what makes the difference
        try (RunningApplication app = start(oneThread, "--easy-extension.enable-session-auto-cleanup=false")) {
            app.get("/free/careless");
            assertEquals("200 left behind: biz.0", app.get("/free"));
        }
    }

    /** The one thread serves everything, and nothing but the code that opened a binding closes it. */
    @Test
    public void testNoAnswerLeavesABindingBehind() throws Exception {
        try (RunningApplication app = start("--server.tomcat.threads.max=1", "--easy-extension.enable-session-auto-cleanup=false")) {
            List<String> endpoints = new ArrayList<>(ENDPOINTS);
            endpoints.addAll(List.of("/timeout", "/missing"));
            for (String endpoint : endpoints) {
                app.get(endpoint, "X-Biz", "biz.1");
                assertEquals("200 nothing bound", app.get("/free"), endpoint);
            }
            assertTrue(app.get("/sync", "X-Biz", "nobody").startsWith("500 "));
            assertEquals("200 nothing bound", app.get("/free"), "no business matched");
            assertEquals("403 ", app.get("/sync", "X-Biz", "biz.1", "X-Stop", "rejected"));
            assertEquals("200 nothing bound", app.get("/free"), "stopped by another interceptor");
            assertTrue(app.get("/sync", "X-Biz", "biz.1", "X-Stop", "error").startsWith("500 "));
            assertEquals("200 nothing bound", app.get("/free"), "another interceptor failed");
        }
    }

    /** Path patterns are those of the controllers: without the context path and the path of the servlet. */
    @Test
    public void testPathPatternsBelowAContextPathAndAServletPath() throws Exception {
        try (RunningApplication app = start("--server.servlet.context-path=/shop", "--spring.mvc.servlet.path=/api")) {
            assertEquals("200 biz.1/5", app.get("/shop/api/sync", "X-Biz", "biz.1"));
            assertEquals("200 nothing bound", app.get("/shop/api/free", "X-Biz", "biz.1"));
            assertEquals("200 biz.1/5", app.get("/shop/api/callable", "X-Biz", "biz.1"));
        }
    }

    @Test
    @Tag("concurrency")
    public void testConcurrentRequestsNeverSeeEachOther() throws Exception {
        assertRequestsAreIsolated("--server.tomcat.threads.max=8");
    }

    @Test
    @Tag("concurrency")
    public void testConcurrentRequestsOnVirtualThreadsNeverSeeEachOther() throws Exception {
        assertRequestsAreIsolated("--spring.threads.virtual.enabled=true");
    }

    /** Without the safety net: every binding must be closed by whoever opened it. */
    private static void assertRequestsAreIsolated(String threads) throws Exception {
        Queue<String> wrong = new ConcurrentLinkedQueue<>();
        try (RunningApplication app = start(threads, "--easy-extension.enable-session-auto-cleanup=false")) {
            List<Thread> clients = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                Random random = new Random(i);
                clients.add(Thread.ofVirtual().start(() -> {
                    for (int request = 0; request < 60; request++) {
                        try {
                            String problem = oneRequest(app, random);
                            if (problem != null) {
                                wrong.add(problem);
                            }
                        } catch (Exception e) {
                            wrong.add(e.toString());
                        }
                    }
                }));
            }
            for (Thread client : clients) {
                client.join();
            }
        }
        assertEquals(List.of(), List.copyOf(wrong));
    }

    private static String oneRequest(RunningApplication app, Random random) throws Exception {
        String expected;
        String actual;
        String endpoint = random.nextInt(5) == 0 ? "/free" : ENDPOINTS.get(random.nextInt(ENDPOINTS.size()));
        String business = "biz." + random.nextInt(ServerApplication.BUSINESSES);
        if (endpoint.equals("/free")) {
            expected = "200 nothing bound";
            actual = app.get(endpoint);
        } else if (random.nextBoolean()) {
            expected = "200 " + business + "/5";
            actual = app.get(endpoint, "X-Biz", business);
        } else {
            expected = "200 " + business + "/-5";
            actual = app.get(endpoint, "X-Biz", business, "X-Negate", "1");
        }
        return expected.equals(actual) ? null : endpoint + ": expected " + expected + " but was " + actual;
    }
}
