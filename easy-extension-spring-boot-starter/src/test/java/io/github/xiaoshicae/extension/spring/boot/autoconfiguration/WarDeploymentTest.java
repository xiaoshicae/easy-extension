package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import io.github.xiaoshicae.extension.spring.boot.warfixture.WarApplication;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.web.SpringServletContainerInitializer;

import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** An application that a servlet container starts must answer like the same application started by its main class. */
public class WarDeploymentTest {

    @Test
    public void testErrorsAreAnsweredLikeInAnExecutableJar(@TempDir Path directory) throws Exception {
        Map<String, String> jar;
        try (RunningApplication app = RunningApplication.start(WarApplication.class)) {
            jar = answers(Integer.parseInt(app.context().getEnvironment().getProperty("local.server.port")));
        }
        Map<String, String> war = war(directory);

        assertEquals(jar, war);
        // an unknown address needs no business, and neither does any error page
        assertEquals("404 application/json {\"status\":404,\"error\":\"Not Found\",\"path\":\"/missing\"}", war.get("/missing"));
        assertEquals("500 application/json {\"status\":500,\"error\":\"Internal Server Error\",\"path\":\"/name\"}", war.get("/name"));
        assertEquals("200 text/plain;charset=UTF-8 retail", war.get("/name as retail"));
        assertEquals("500 application/json {\"status\":500,\"error\":\"Internal Server Error\",\"path\":\"/failing\"}", war.get("/failing as retail"));
    }

    private static Map<String, String> answers(int port) throws Exception {
        Map<String, String> answers = new LinkedHashMap<>();
        for (String path : List.of("/missing", "/name", "/failing")) {
            answers.put(path, answer(RunningApplication.send(port, path)));
            answers.put(path + " as retail", answer(RunningApplication.send(port, path, "X-Tenant", "retail")));
        }
        return answers;
    }

    private static String answer(HttpResponse<String> response) {
        return response.statusCode() + " " + response.headers().firstValue("Content-Type").orElse("") + " "
                + response.body().replaceAll("\"timestamp\":\"[^\"]*\",", "");
    }

    private static Map<String, String> war(Path directory) throws Exception {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        Level level = root.getLevel();
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(directory.toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        Context context = tomcat.addContext("", directory.toString());
        context.addServletContainerInitializer(new SpringServletContainerInitializer(), Set.of(WarApplication.class));
        try {
            tomcat.start();
            return answers(tomcat.getConnector().getLocalPort());
        } finally {
            tomcat.stop();
            tomcat.destroy();
            root.setLevel(level);
        }
    }
}
