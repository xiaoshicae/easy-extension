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

    private URL module(String name, String metadata) throws Exception {
        Path file = dir.resolve(name).resolve("META-INF/easy-extension/metadata.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, metadata);
        return dir.resolve(name).toUri().toURL();
    }

    @Test
    public void testEveryModuleIsReadAndABrokenOneIsSkipped() throws Exception {
        URL[] modules = {module("orders", "{\"classes\": [{\"qualifiedName\": \"x.Order\", \"sourceCode\": \"order\"}]}"),
                module("broken", "{\"classes\": [{\"qualifiedName\": \"x.Broken\","), module("empty", "{}"),
                module("pay", "{\"classes\": [{\"sourceCode\": \"no name\"}, {\"qualifiedName\": \"x.Pay\", \"sourceCode\": \"pay\"}]}")};
        try (URLClassLoader loader = new URLClassLoader(modules, null)) {
            MetadataJsonReader reader = new MetadataJsonReader();
            reader.load(new PathMatchingResourcePatternResolver(loader));

            assertEquals("order", reader.findByQualifiedName("x.Order").getSourceCode());
            assertEquals("pay", reader.findByQualifiedName("x.Pay").getSourceCode());
            assertEquals("x.Pay", reader.findByQualifiedName("x.Pay").getQualifiedName());
            assertNull(reader.findByQualifiedName("x.Broken"));
        }
    }

    /** An application may replace a class of a library by one of its own with the same name. */
    @Test
    public void testTheEntryOfTheClassThatIsLoadedCounts() throws Exception {
        String entry = "{\"classes\": [null, {\"qualifiedName\": \"x.Vip\", \"sourceCode\": \"%s\"}]}";
        URL[] modules = {module("application", entry.formatted("replaced")), module("library", entry.formatted("original"))};
        try (URLClassLoader loader = new URLClassLoader(modules, null)) {
            MetadataJsonReader reader = new MetadataJsonReader();
            assertNull(reader.findByQualifiedName(null), "a local class has no such name");
            reader.load(new PathMatchingResourcePatternResolver(loader));

            assertEquals("replaced", reader.findByQualifiedName("x.Vip").getSourceCode());
            assertNull(reader.findByQualifiedName(null));
        }
    }
}
