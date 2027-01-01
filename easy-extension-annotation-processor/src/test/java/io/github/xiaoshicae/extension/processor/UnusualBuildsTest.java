package io.github.xiaoshicae.extension.processor;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import org.junit.jupiter.api.Test;

import javax.annotation.processing.Processor;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Whatever a build looks like: the processor only describes classes, so it must not be what breaks it. */
public class UnusualBuildsTest extends CompilationSupport {

    private static List<Processor> processor() {
        return List.of(new EasyExtensionAnnotationProcessor());
    }

    /** The admin reads UTF-8, like every reader of JSON. */
    @Test
    public void testTheFileIsUtf8WhateverTheEncodingOfTheSources() throws Exception {
        Charset gbk = Charset.forName("GBK");
        Path pay = dir.resolve("Pay.java");
        Path other = Files.writeString(dir.resolve("Other.java"), IMPORTS + "/** 其他 */ @ExtensionPoint public interface Other {}", gbk);
        Files.writeString(pay, IMPORTS + "/** 支付方式 */ @ExtensionPoint public interface Pay {}", gbk);
        compileWith(List.of("-encoding", "GBK"), processor(), List.of(), pay, other);
        assertTrue(json().contains("\"javadoc\": \"支付方式\""), json());
        assertEquals(Files.readString(pay, gbk), entries().get("demo.Pay").sourceCode());

        // the entry of a class that is not compiled again is read and written once more
        String full = json();
        compileWith(List.of("-encoding", "GBK"), processor(), List.of(), other);
        assertEquals(full, json());
    }

    @Test
    public void testTheOrderOfTheSourcesDoesNotMatter() throws Exception {
        Path a = source("A", "@ExtensionPoint public interface A {}");
        Path b = source("B", "@Ability(code = \"b\") @DefaultImplementation public class B implements A {}");
        Path c = source("C", "@Business(code = \"c\") public class C {}");
        compile(a, b, c);
        String first = json();
        assertEquals(3, first.split("\"qualifiedName\"", -1).length - 1, "one entry for a class with two annotations: " + first);
        for (Path[] order : new Path[][]{{c, b, a}, {b}, {c, a}}) {
            compile(order);
            assertEquals(first, json(), "after compiling " + List.of(order));
        }
        Files.delete(metadata());
        compile(c, b, a);
        assertEquals(first, json());
    }

    @Test
    public void testADamagedFileIsWrittenAgain() throws Exception {
        Path pay = source("Pay", "@ExtensionPoint public interface Pay {}");
        compile(pay);
        String intact = json();
        for (String damage : new String[]{"\\u00zz", "\\", "\\u12", "\"", "{", "}", "\0"}) {
            Files.writeString(metadata(), intact.replace("public interface", damage));
            compile(pay);
            assertEquals(intact, json(), "after " + damage);
        }
    }

    /** The sources of a module of this name, which has the annotations inside because core is no named module. */
    private Path[] module(String name) throws Exception {
        Path root = Files.createDirectories(dir.resolve("modules").resolve(name));
        Path pay = Files.createDirectories(root.resolve("demo")).resolve("Pay.java");
        return new Path[]{Files.writeString(root.resolve("module-info.java"), "module " + name + " { }"),
                Files.writeString(pay, IMPORTS + "@ExtensionPoint public interface Pay {}")};
    }

    private static String annotationsInside(String module) throws Exception {
        return "--patch-module=" + module + "=" + Path.of(ExtensionPoint.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    @Test
    public void testAModule() throws Exception {
        compileWith(List.of(annotationsInside("shop")), processor(), List.of(), module("shop"));
        assertEquals(Set.of("demo.Pay"), entries().keySet());
    }

    /** There is no telling which of them the file belongs to. */
    @Test
    public void testSeveralModulesInOneRun() throws Exception {
        Path[] shop = module("shop");
        Path[] depot = module("depot");
        String output = compileWith(List.of(annotationsInside("shop"), annotationsInside("depot"), "--module-source-path", dir.resolve("modules").toString()),
                processor(), List.of(), shop[0], shop[1], depot[0], depot[1]);
        assertTrue(Files.exists(dir.resolve("classes/shop/demo/Pay.class")), "compiled all the same");
        assertTrue(output.contains("[easy-extension] " + EasyExtensionAnnotationProcessor.OUTPUT_PATH + " is not written"), output);
    }

    /** Other compilers, e.g. that of Eclipse, may lack the classes of javac altogether. */
    @Test
    public void testACompilerWithoutTheClassesOfJavac() throws Exception {
        ClassLoader withoutJavac = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.sun.source.")) {
                    throw new ClassNotFoundException(name);
                }
                if (!name.startsWith(EasyExtensionAnnotationProcessor.class.getPackageName())) {
                    return super.loadClass(name, resolve);
                }
                Class<?> loaded = findLoadedClass(name);
                return loaded != null ? loaded : define(name);
            }

            private Class<?> define(String name) throws ClassNotFoundException {
                try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    byte[] bytes = in.readAllBytes();
                    return defineClass(name, bytes, 0, bytes.length);
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
        };
        Processor processor = (Processor) withoutJavac.loadClass(EasyExtensionAnnotationProcessor.class.getName()).getDeclaredConstructor().newInstance();
        String output = compile(List.of(processor), List.of(), source("Pay", "/** Pays. */ @ExtensionPoint public interface Pay {}"));
        assertTrue(output.contains("Trees API not available"), output);
        assertTrue(json().contains("\"javadoc\": \"Pays.\""), json());
        assertEquals("", entries().get("demo.Pay").sourceCode());
    }

    @Test
    public void testEveryKindOfType() throws Exception {
        Path types = source("Types", """
                public class Types {
                    @ExtensionPoint public interface Price<T extends Comparable<T>> { <R> R calc(T order, java.util.function.Function<T, R> f); }
                    @Ability(code = "record") public record Rate(int percent) { }
                    @DefaultImplementation public enum Free { ONE { void x() { } }; void x() { } }
                }
                """);
        compile(types);
        assertEquals(Set.of("demo.Types.Price", "demo.Types.Rate", "demo.Types.Free"), entries().keySet());
        for (MetadataJson.Entry entry : entries().values()) {
            assertEquals(Files.readString(types), entry.sourceCode(), entry.qualifiedName());
        }
    }
}
