package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.RunningHost.*;
import static org.junit.jupiter.api.Assertions.*;

/** Several people open the page while somebody refreshes the sources. */
@Tag("concurrency")
public class AdminConcurrencyTest {

    @Test
    public void testEveryoneSeesTheSameWhileTheCacheIsRefreshed() throws Exception {
        try (RunningHost app = start(); ExecutorService pool = Executors.newFixedThreadPool(16)) {
            Set<String> answers = new ConcurrentSkipListSet<>();
            Callable<Void> read = () -> {
                HttpResponse<String> response = app.get(API + "/extension-points");
                answers.add(response.statusCode() + " " + response.body().replaceAll("\"timestamp\":[^,}]+", ""));
                return null;
            };
            Callable<Void> refresh = () -> {
                assertEquals(200, app.send("POST", API + "/cache/refresh").statusCode());
                return null;
            };
            List<Callable<Void>> requests = IntStream.range(0, 200).mapToObj(i -> i % 10 == 9 ? refresh : read).toList();
            for (Future<Void> request : pool.invokeAll(requests)) {
                request.get();
            }
            assertEquals(1, answers.size(), answers.toString());
            assertTrue(answers.iterator().next().startsWith("200 {\"code\":\"A00000\""), answers.toString());
        }
    }
}
