package io.github.xiaoshicae.extension.admin.aotfixture;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Runs in a JVM of its own: opens its admin with and without credentials, prints the answers and ends.
 */
@SpringBootApplication
public class ProcessedHost {

    public static void main(String[] args) throws Exception {
        SpringApplication application = new SpringApplication(ProcessedHost.class);
        application.setDefaultProperties(Map.of("easy-extension.admin.enable", "true", "easy-extension.allow-unknown-business", "true"));
        try (ConfigurableApplicationContext context = application.run(args)) {
            String admin = "http://127.0.0.1:" + context.getEnvironment().getProperty("local.server.port") + "/easy-extension-admin";
            System.out.println("page: " + status(admin, "nobody"));
            System.out.println("without credentials: " + status(admin + "/easy-extension-api/businesses", "nobody"));
            System.out.println("with credentials: " + status(admin + "/easy-extension-api/businesses", "ops:s3cr3t"));
        }
    }

    private static int status(String uri, String credentials) throws Exception {
        String header = "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create(uri)).header("Authorization", header).build();
        return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
                .send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
