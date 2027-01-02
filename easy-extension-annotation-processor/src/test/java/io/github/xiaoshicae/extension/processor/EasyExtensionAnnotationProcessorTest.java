package io.github.xiaoshicae.extension.processor;

import org.junit.jupiter.api.Test;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compiles real sources with the processor and reads the metadata.json it leaves behind.
 */
public class EasyExtensionAnnotationProcessorTest extends CompilationSupport {
    @Test
    public void testSourceAndJavadocAreExtracted() throws Exception {
        Path pay = source("Pay", "/** How to pay. */\n@ExtensionPoint(version = 3)\npublic interface Pay { @Ability(code = \"n\") class Nested {} }");
        compile(pay);

        assertEquals(Set.of("demo.Pay", "demo.Pay.Nested"), entries().keySet());
        assertEquals(Files.readString(pay), entries().get("demo.Pay").sourceCode());
        assertTrue(json().contains("\"javadoc\": \"How to pay.\""), json());
        assertTrue(json().contains("\"version\": 3"), json());
    }

    /** The admin of another version may read the file: field names and structure are a contract. */
    @Test
    public void testTheStructureOfTheFile() throws Exception {
        Path shop = source("Shop", "/** Sells. */ @Business(code = \"shop\", abilities = {Shop.Fast.class, Self.class}) public class Shop {"
                + " @Ability(code = \"fast\", requires = {}) public static class Fast {} }");
        compile(shop);

        String source = JsonWriter.quote(Files.readString(shop));
        assertEquals("""
                {
                  "version": "2.0",
                  "classes": [
                    {
                      "className": "Shop",
                      "qualifiedName": "demo.Shop",
                      "annotationType": "Business",
                      "sourceCode": %s,
                      "javadoc": "Sells.",
                      "annotationAttributes": {
                        "code": "shop",
                        "abilities": ["demo.Shop.Fast", "io.github.xiaoshicae.extension.core.annotation.Self"]
                      }
                    },
                    {
                      "className": "Fast",
                      "qualifiedName": "demo.Shop.Fast",
                      "annotationType": "Ability",
                      "sourceCode": %s,
                      "javadoc": "",
                      "annotationAttributes": {
                        "code": "fast",
                        "requires": [],
                        "excludes": []
                      }
                    }
                  ]
                }""".formatted(source, source), json());
    }

    // ---- incremental builds: Gradle passes the names of classes whose sources it does not compile again

    private Path sourceFile(String name, String content) throws Exception {
        Path file = dir.resolve("src/main/java/demo").resolve(name + ".java");
        Files.createDirectories(file.getParent());
        return Files.writeString(file, IMPORTS + content);
    }

    @Test
    public void testASourceThatIsNotCompiledAgainIsReadFromDisk() throws Exception {
        Path pay = sourceFile("Pay", "@ExtensionPoint public interface Pay { @Ability(code = \"n\") class Nested {} }");
        compile(pay);
        Files.delete(dir.resolve("classes").resolve(EasyExtensionAnnotationProcessor.OUTPUT_PATH)); // as a clean build would

        compile(List.of(new EasyExtensionAnnotationProcessor()), List.of("demo.Pay", "demo.Pay.Nested"), source("Other", "class Other {}"));

        assertEquals(Files.readString(pay), entries().get("demo.Pay").sourceCode());
        assertEquals(Files.readString(pay), entries().get("demo.Pay.Nested").sourceCode(), "in the file of its top-level class");
    }

    @Test
    public void testASourceThatCannotBeFoundKeepsItsPreviousEntry() throws Exception {
        Path pay = source("Pay", "@ExtensionPoint public interface Pay {}");
        String source = Files.readString(pay);
        compile(pay);

        List<String> again = List.of("demo.Pay");
        compile(List.of(new EasyExtensionAnnotationProcessor()), again, source("Other", "class Other {}"));
        assertEquals(source, entries().get("demo.Pay").sourceCode());

        // never seen with its source: listed without it, the admin looks for it at runtime
        Files.delete(dir.resolve("classes").resolve(EasyExtensionAnnotationProcessor.OUTPUT_PATH));
        compile(List.of(new EasyExtensionAnnotationProcessor()), again, source("Other", "class Other {}"));
        assertEquals("", entries().get("demo.Pay").sourceCode());
    }

    // ---- next to other processors

    /** Generates an extension point, and records which annotations it is asked about. */
    private static final class Generator extends AbstractProcessor {
        private final Set<String> seen = new TreeSet<>();

        @Override
        public Set<String> getSupportedAnnotationTypes() {
            return Set.of("io.github.xiaoshicae.extension.core.annotation.*");
        }

        @Override
        public SourceVersion getSupportedSourceVersion() {
            return SourceVersion.latestSupported();
        }

        @Override
        public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
            if (seen.isEmpty() && !annotations.isEmpty()) {
                try (Writer writer = processingEnv.getFiler().createSourceFile("demo.Generated").openWriter()) {
                    writer.write(IMPORTS + "@ExtensionPoint public interface Generated {}");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            annotations.forEach(annotation -> seen.add(annotation.getSimpleName().toString()));
            return false;
        }
    }

    @Test
    public void testGeneratedClassesAreIncludedAndOtherProcessorsStillSeeTheAnnotations() throws Exception {
        Generator other = new Generator();
        compile(List.of(new EasyExtensionAnnotationProcessor(), other), List.of(), source("Fast", "@Ability(code = \"f\") public class Fast {}"));

        assertEquals(Set.of("Ability", "ExtensionPoint"), other.seen);
        assertEquals(Set.of("demo.Fast", "demo.Generated"), entries().keySet());
        assertTrue(entries().get("demo.Generated").sourceCode().endsWith("public interface Generated {}"));
    }

    /** Hides the environment of javac, as IntelliJ IDEA and Gradle do: the source is not available from the compiler then. */
    private static final class Wrapped extends AbstractProcessor {
        private final Processor delegate = new EasyExtensionAnnotationProcessor();

        @Override
        public synchronized void init(ProcessingEnvironment env) {
            delegate.init((ProcessingEnvironment) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ProcessingEnvironment.class}, (proxy, method, args) -> method.invoke(env, args)));
        }

        @Override
        public Set<String> getSupportedAnnotationTypes() {
            return delegate.getSupportedAnnotationTypes();
        }

        @Override
        public SourceVersion getSupportedSourceVersion() {
            return delegate.getSupportedSourceVersion();
        }

        @Override
        public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
            return delegate.process(annotations, round);
        }
    }

    @Test
    public void testAWrappedCompilerEnvironmentOnlyCostsTheShortcut() throws Exception {
        Path pay = sourceFile("Pay", "/** Pays. */ @ExtensionPoint public interface Pay {}");
        String output = compile(List.of(new Wrapped()), List.of(), pay, sourceFile("Fast", "@Ability(code = \"f\") public class Fast {}"));

        assertEquals(Files.readString(pay), entries().get("demo.Pay").sourceCode());
        assertTrue(json().contains("\"javadoc\": \"Pays.\""), json());
        assertEquals(2, output.split("Trees API not available", -1).length, "said once: " + output);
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
    public void testAPartialBuildWritesTheSameFileAsAFullOne() throws Exception {
        Path a = source("A", "@Ability(code = \"a\") public class A {}");
        compile(a, source("B", "@Ability(code = \"b\") public class B { String json = \"{\\\"}\"; }"));
        String full = json();
        compile(a);

        assertEquals(full, json());
    }

    @Test
    public void testAFileThatWasCutOffDoesNotStopTheBuild() throws Exception {
        Path a = source("A", "@Ability(code = \"a\") public class A {}");
        Path b = source("B", "@Ability(code = \"b\") public class B {}");
        compile(a, b);
        String full = json();
        Path file = dir.resolve("classes").resolve(EasyExtensionAnnotationProcessor.OUTPUT_PATH);
        for (int length = 0; length < full.length(); length += 7) {
            Files.writeString(file, full.substring(0, length));
            assertTrue(Set.of("demo.A", "demo.B").containsAll(entries().keySet()), "cut off after " + length);
        }

        Files.writeString(file, full.substring(0, full.indexOf("\"className\": \"B\"")));
        compile(b);
        assertEquals(Set.of("demo.A", "demo.B"), entries().keySet());
        assertEquals(Files.readString(a), entries().get("demo.A").sourceCode());
    }

    @Test
    public void testAFileThatCannotBeWrittenFailsTheBuild() throws Exception {
        Files.createDirectories(dir.resolve("classes"));
        Files.createFile(dir.resolve("classes/META-INF")); // no directory can be created there
        Path pay = source("Pay", "@ExtensionPoint public interface Pay {}");

        AssertionError failure = assertThrows(AssertionError.class, () -> compile(pay));
        assertTrue(failure.getMessage().contains("[easy-extension] Failed to write " + EasyExtensionAnnotationProcessor.OUTPUT_PATH), failure.getMessage());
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

    /** The file ends up in the JAR: it must not hold the sources of classes that have nothing to do with the framework. */
    @Test
    public void testClassesWithOtherAnnotationsAreLeftOut() throws Exception {
        compile(source("A", "@ExtensionPoint public interface A {}"), source("Internal", "@Deprecated public class Internal {}"));

        assertEquals(Set.of("demo.A"), entries().keySet());
        assertFalse(json().contains("Internal"), json());
    }

    @Test
    public void testNoFileWithoutAnnotatedClasses() throws Exception {
        compile(source("Plain", "public class Plain {}"), source("Internal", "@Deprecated public class Internal {}"));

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
