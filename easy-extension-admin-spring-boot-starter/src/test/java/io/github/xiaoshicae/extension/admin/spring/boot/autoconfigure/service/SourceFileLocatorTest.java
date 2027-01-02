package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A class that was compiled to {@code project/module/target/classes}, as if the application ran in an IDE; the tests put
 * sources in different places around it.
 */
public class SourceFileLocatorTest {
    private static final String FILE = "demo/Pay.java";

    @TempDir
    Path dir;
    private URLClassLoader loader;

    @BeforeEach
    void compileModule() throws Exception {
        Path classes = Files.createDirectories(dir.resolve("project/module/target/classes"));
        Files.createFile(dir.resolve("project/module/pom.xml"));
        Path source = Files.writeString(dir.resolve("Pay.java"), "package demo; public interface Pay { class Nested {} }");
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-d", classes.toString(), source.toString()));
        loader = new URLClassLoader(new URL[]{classes.toUri().toURL()}, null);
    }

    @AfterEach
    void closeLoader() throws Exception {
        loader.close();
    }

    private void write(String sourceRoot, String content) throws Exception {
        Path file = dir.resolve("project").resolve(sourceRoot).resolve(FILE);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private String find(String name) throws Exception {
        return SourceFileLocator.find(loader.loadClass(name));
    }

    @Test
    public void testTheSourceOfTheModuleIsFound() throws Exception {
        write("module/src/main/java", "interface Pay { /* 支付 */ }");
        assertEquals("interface Pay { /* 支付 */ }", find("demo.Pay"));
        assertEquals("interface Pay { /* 支付 */ }", find("demo.Pay$Nested"), "in the file of its top-level class");
    }

    @Test
    public void testMainSourcesComeBeforeAPlainSourceRoot() throws Exception {
        write("module/src", "plain");
        assertEquals("plain", find("demo.Pay"));
        write("module/src/main/java", "main");
        assertEquals("main", find("demo.Pay"));
    }

    @Test
    public void testTheSearchEndsAtTheProjectOfTheClass() throws Exception {
        write("src/main/java", "another class of the same name");
        assertNull(find("demo.Pay"));
    }

    @Test
    public void testClassesWithoutALocationHaveNoSource() {
        assertNull(SourceFileLocator.find(String.class));
    }

    /** As if the application was started in the directory that contains the modules; here, {@code target} is such a module. */
    @Test
    public void testTheModulesBelowTheWorkingDirectoryAreSearchedToo() throws Exception {
        Path file = Path.of("target/src/main/java/demo/OnlyInThisModule.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "package demo; class OnlyInThisModule {}");
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none",
                "-d", dir.resolve("project/module/target/classes").toString(), file.toString()));

        assertEquals("package demo; class OnlyInThisModule {}", find("demo.OnlyInThisModule"));
    }

    @Test
    public void testTheWorkingDirectoryIsSearchedToo() {
        String source = SourceFileLocator.find(SourceFileLocator.class);
        assertTrue(source != null && source.contains("final class SourceFileLocator"), source);
    }
}
