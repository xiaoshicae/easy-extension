package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.webfixture.HostApplication;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The application of {@link HostApplication} with the admin module, listening on a port of its own. Requests carry no
 * credentials and no tenant unless given as header name/value pairs, and redirects are not followed.
 */
record RunningHost(ConfigurableApplicationContext context) implements AutoCloseable {
    static final String ADMIN = "/easy-extension-admin";
    static final String API = ADMIN + "/easy-extension-api";
    static final String BUSINESSES = API + "/businesses";
    static final String PAGE = ADMIN + "/easy-extension-admin-ui/latest/index.html";

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    static RunningHost start(String... args) {
        return start(new Class<?>[]{HostApplication.class}, args);
    }

    /** The admin is on, unless the arguments say something about it themselves. */
    static RunningHost start(Class<?>[] sources, String... args) {
        boolean decided = List.of(args).stream().anyMatch(arg -> arg.startsWith("--easy-extension.admin.enable"));
        return startAsConfigured(sources, decided ? args : with(args, "--easy-extension.admin.enable=true"));
    }

    static RunningHost startAsConfigured(Class<?>[] sources, String... args) {
        // not all addresses: another program may use the same port on 127.0.0.1, and would answer the requests
        return new RunningHost(new SpringApplication(sources).run(with(args, "--server.address=127.0.0.1", "--server.port=0",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR")));
    }

    /** The message of the innermost exception that keeps the application from starting. */
    static String startupFailure(String... args) {
        return startupFailure(new Class<?>[]{HostApplication.class}, args);
    }

    static String startupFailure(Class<?>[] sources, String... args) {
        Throwable cause = assertThrows(Exception.class, () -> start(sources, args).close());
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage();
    }

    static String[] with(String[] args, String... more) {
        List<String> all = new ArrayList<>(List.of(args));
        all.addAll(List.of(more));
        return all.toArray(String[]::new);
    }

    static String basic(String credentials) {
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    String port() {
        return context.getEnvironment().getProperty("local.server.port");
    }

    HttpResponse<String> send(String method, String path, String... headers) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port() + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (headers.length > 0) {
            request.headers(headers);
        }
        return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String path, String... headers) throws IOException, InterruptedException {
        return send("GET", path, headers);
    }

    int status(String path, String... headers) throws IOException, InterruptedException {
        return get(path, headers).statusCode();
    }

    @Override
    public void close() {
        context.close();
    }
}
