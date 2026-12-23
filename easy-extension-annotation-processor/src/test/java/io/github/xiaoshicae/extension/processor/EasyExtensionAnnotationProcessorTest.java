package io.github.xiaoshicae.extension.processor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compiles real sources with the processor and reads the metadata.json it leaves behind.
 */
public class EasyExtensionAnnotationProcessorTest {
    private static final String IMPORTS = "package demo;\nimport io.github.xiaoshicae.extension.core.annotation.*;\n";

    @TempDir
    Path dir;

    private Path source(String name, String content) throws Exception {
        Path file = dir.resolve("sources/demo").resolve(name + ".java");
        Files.createDirectories(file.getParent());
        return Files.writeString(file, IMPORTS + content);
    }

    private void compile(Path... sources) throws Exception {
        Path classes = Files.createDirectories(dir.resolve("classes"));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StringWriter output = new StringWriter();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(null, null, null)) {
            JavaCompiler.CompilationTask task = compiler.getTask(output, files, null,
                    List.of("-d", classes.toString(), "-cp", classes + File.pathSeparator + System.getProperty("java.class.path")),
                    null, files.getJavaFileObjects(sources));
            task.setProcessors(List.of(new EasyExtensionAnnotationProcessor()));
            assertTrue(task.call(), output.toString());
        }
    }

    private String json() throws Exception {
        return Files.readString(dir.resolve("classes").resolve(EasyExtensionAnnotationProcessor.OUTPUT_PATH));
    }

    private Map<String, MetadataJson.Entry> entries() throws Exception {
        return MetadataJson.read(json());
    }

    @Test
    public void testSourceAndJavadocAreExtracted() throws Exception {
        Path pay = source("Pay", "/** How to pay. */\n@ExtensionPoint(version = 3)\npublic interface Pay { @Ability(code = \"n\") class Nested {} }");
        compile(pay);

        assertEquals(Set.of("demo.Pay", "demo.Pay.Nested"), entries().keySet());
        assertEquals(Files.readString(pay), entries().get("demo.Pay").sourceCode());
        assertTrue(json().contains("\"javadoc\": \"How to pay.\""), json());
        assertTrue(json().contains("\"version\": 3"), json());
    }

    @Test
    public void testTheSameSourcesProduceTheSameFile() throws Exception {
        Path pay = source("Pay", "@ExtensionPoint public interface Pay {}");
        compile(pay);
        String first = json();
        compile(pay);

        assertEquals(first, json());
    }

    @Test
    public void testAPartialBuildKeepsTheOtherEntriesUnlessTheyAreGone() throws Exception {
        Path a = source("A", "@ExtensionPoint public interface A {}");
        compile(a, source("B", "@ExtensionPoint public interface B {}"), source("C", "@ExtensionPoint public interface C {}"));
        assertEquals(Set.of("demo.A", "demo.B", "demo.C"), entries().keySet());

        Files.delete(dir.resolve("classes/demo/B.class"));
        compile(a);

        assertEquals(Set.of("demo.A", "demo.C"), entries().keySet());
    }

    @Test
    public void testAnEntryWhoseAnnotationWasRemovedIsDropped() throws Exception {
        compile(source("A", "@ExtensionPoint public interface A {}"), source("B", "@ExtensionPoint public interface B {}"));
        compile(source("A", "public interface A {}"), source("C", "@ExtensionPoint public interface C {}"));

        assertEquals(Set.of("demo.B", "demo.C"), entries().keySet());
    }

    @Test
    public void testTheLastEntryIsDroppedToo() throws Exception {
        compile(source("A", "@ExtensionPoint public interface A {}"));
        Files.delete(dir.resolve("classes/demo/A.class"));
        compile(source("Plain", "public class Plain {}"));

        assertTrue(entries().isEmpty(), json());
    }

    @Test
    public void testNoFileWithoutAnnotatedClasses() throws Exception {
        compile(source("Plain", "public class Plain {}"));

        assertFalse(Files.exists(dir.resolve("classes").resolve(EasyExtensionAnnotationProcessor.OUTPUT_PATH)));
    }

    @Test
    public void testSpecialCharactersSurviveWritingAndReading() {
        String source = "\"quoted\" \\ back { } [ ] \n\r\t\b\f\u0001 \"sourceCode\": \"x\" 中文";
        ClassMetadata metadata = new ClassMetadata("A", "x.A", "Ability", source, "", Map.of("abilities", Arrays.asList("a", "b")));
        String json = MetadataJson.write("2.0", List.of(metadata, metadata.withSourceCode("")), List.of());
        MetadataJson.Entry entry = MetadataJson.read(MetadataJson.write("2.0", List.of(metadata), List.of())).get("x.A");

        assertEquals(source, entry.sourceCode());
        assertEquals(entry, MetadataJson.read(MetadataJson.write("2.0", List.of(), List.of(entry))).get("x.A"));
        assertEquals("", MetadataJson.read(json).get("x.A").sourceCode());
        assertTrue(MetadataJson.read("not json").isEmpty());
    }
}
