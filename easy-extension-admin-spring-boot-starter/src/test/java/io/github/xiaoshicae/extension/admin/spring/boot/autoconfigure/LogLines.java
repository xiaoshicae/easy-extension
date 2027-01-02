package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Spring Boot resets logback while an application starts, which drops appenders: this reads the console instead.
 */
final class LogLines {
    private LogLines() {
    }

    /** How many lines with this text the action logs. */
    static long count(String text, Runnable action) {
        PrintStream console = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            action.run();
        } finally {
            System.setOut(console);
        }
        return captured.toString(StandardCharsets.UTF_8).lines().filter(line -> line.contains(text)).count();
    }
}
