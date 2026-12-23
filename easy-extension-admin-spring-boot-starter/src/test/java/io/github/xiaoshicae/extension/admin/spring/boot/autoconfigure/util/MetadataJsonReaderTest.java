package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class MetadataJsonReaderTest {
    @TempDir
    Path dir;

    @Test
    public void testReadsEntriesAndReloadsFromTheSamePlace() throws Exception {
        Path file = dir.resolve("META-INF/easy-extension/metadata.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                {"version": "2.0", "generatedAt": "ignored", "classes": [
                  {"className": "A", "qualifiedName": "x.A", "sourceCode": "a\\u0001\\b\\f \\"{", "javadoc": "doc", "annotationAttributes": {"code": "a"}},
                  {"qualifiedName": "x.B"}]}
                """);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{dir.toUri().toURL()}, null)) {
            MetadataJsonReader reader = new MetadataJsonReader();
            reader.load(new PathMatchingResourcePatternResolver(loader));

            assertEquals("a\u0001\b\f \"{", reader.findByQualifiedName("x.A").getSourceCode());
            assertEquals("doc", reader.findByQualifiedName("x.A").getJavadoc());
            assertEquals("", reader.findByQualifiedName("x.B").getSourceCode());
            assertNull(reader.findByQualifiedName("x.C"));

            Files.writeString(file, "{\"classes\": [{\"qualifiedName\": \"x.C\"}]}");
            reader.reload();
            assertNotNull(reader.findByQualifiedName("x.C"));
            assertNull(reader.findByQualifiedName("x.A"));

            Files.writeString(file, "not json");
            reader.reload();
            assertNull(reader.findByQualifiedName("x.C"));
        }
    }
}
