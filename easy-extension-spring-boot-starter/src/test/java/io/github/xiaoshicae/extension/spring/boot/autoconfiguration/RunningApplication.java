package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * An application that listens on a port of its own, and a client for it. Starting one sets the log level of the whole JVM,
 * which other tests read warnings from: closing it restores the level.
 */
final class RunningApplication implements AutoCloseable {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final Logger ROOT = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);

    private final Level levelBefore;
    private final ConfigurableApplicationContext context;

    private RunningApplication(Level levelBefore, ConfigurableApplicationContext context) {
        this.levelBefore = levelBefore;
        this.context = context;
    }

    static RunningApplication start(Class<?> application, String... args) {
        List<String> all = new ArrayList<>(List.of(args));
        all.addAll(List.of("--server.address=127.0.0.1", "--server.port=0", "--spring.main.banner-mode=off", "--logging.level.root=ERROR"));
        Level level = ROOT.getLevel();
        try {
            return new RunningApplication(level, SpringApplication.run(application, all.toArray(String[]::new)));
        } catch (RuntimeException e) {
            ROOT.setLevel(level);
            throw e;
        }
    }

    ConfigurableApplicationContext context() {
        return context;
    }

    /** Status and body of the answer. */
    String get(String path, String... headers) throws IOException, InterruptedException {
        HttpResponse<String> response = send(Integer.parseInt(context.getEnvironment().getProperty("local.server.port")), path, headers);
        return response.statusCode() + " " + response.body().replace("data:", "").strip();
    }

    static HttpResponse<String> send(int port, String path, String... headers) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Override
    public void close() {
        context.close();
        ROOT.setLevel(levelBefore);
    }
}
