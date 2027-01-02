package io.github.xiaoshicae.extension.processor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The classes are written to {@code project/module/target/classes}; the tests put sources in different places around it.
 */
public class SourceFileLocatorTest {
    private static final String FILE = "demo/Pay.java";

    @TempDir
    Path dir;
    private Path classes;

    @BeforeEach
    void createModule() throws Exception {
        classes = Files.createDirectories(dir.resolve("project/module/target/classes"));
        Files.createFile(dir.resolve("project/module/pom.xml"));
    }

    private void write(String sourceRoot, String content) throws Exception {
        Path file = dir.resolve("project").resolve(sourceRoot).resolve(FILE);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    public void testTheSourceOfTheModuleIsFound() throws Exception {
        write("module/src/main/java", "interface Pay { /* 支付 */ }");
        assertEquals("interface Pay { /* 支付 */ }", SourceFileLocator.find(classes, FILE));
    }

    @Test
    public void testMainSourcesComeBeforeAPlainSourceRoot() throws Exception {
        write("module/src", "plain");
        assertEquals("plain", SourceFileLocator.find(classes, FILE));
        write("module/src/main/java", "main");
        assertEquals("main", SourceFileLocator.find(classes, FILE));
    }

    @Test
    public void testTheSearchEndsAtTheProjectOfTheClasses() throws Exception {
        write("src/main/java", "another class of the same name");
        assertNull(SourceFileLocator.find(classes, FILE));
    }

    @Test
    public void testAnUnknownOutputDirectoryIsNoProblem() {
        assertNull(SourceFileLocator.find(null, FILE));
    }

    @Test
    public void testTheWorkingDirectoryIsSearchedToo() {
        String file = SourceFileLocatorTest.class.getPackageName().replace('.', '/') + "/SourceFileLocator.java";
        String source = SourceFileLocator.find(null, file);
        assertTrue(source != null && source.contains("final class SourceFileLocator"), source);
    }

    /** As if the build was started in the directory that contains the modules; here, {@code target} is such a module. */
    @Test
    public void testTheModulesBelowTheWorkingDirectoryAreSearchedToo() throws Exception {
        Path file = Path.of("target/src/main/java/demo/OnlyInThisModule.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "class OnlyInThisModule {}");

        assertEquals("class OnlyInThisModule {}", SourceFileLocator.find(classes, "demo/OnlyInThisModule.java"));
    }
}
