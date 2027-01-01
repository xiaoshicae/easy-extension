package io.github.xiaoshicae.extension.processor;

import org.junit.jupiter.api.io.TempDir;

import javax.annotation.processing.Processor;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Runs javac with the processor, in a directory of its own for every test. */
abstract class CompilationSupport {
    static final String IMPORTS = "package demo;\nimport io.github.xiaoshicae.extension.core.annotation.*;\n";

    @TempDir
    Path dir;

    Path source(String name, String content) throws Exception {
        Path file = dir.resolve("sources/demo").resolve(name + ".java");
        Files.createDirectories(file.getParent());
        return Files.writeString(file, IMPORTS + content);
    }

    void compile(Path... sources) throws Exception {
        compile(List.of(new EasyExtensionAnnotationProcessor()), List.of(), sources);
    }

    /**
     * @param compiledClasses names of classes that are processed again from their class files, as Gradle does in
     *                        incremental builds
     * @return what the compiler printed
     */
    String compile(List<Processor> processors, List<String> compiledClasses, Path... sources) throws Exception {
        return compileWith(List.of(), processors, compiledClasses, sources);
    }

    String compileWith(List<String> options, List<Processor> processors, List<String> compiledClasses, Path... sources) throws Exception {
        Path classes = Files.createDirectories(dir.resolve("classes"));
        List<String> all = new ArrayList<>(List.of("-d", classes.toString(),
                "-cp", classes + File.pathSeparator + System.getProperty("java.class.path")));
        all.addAll(options);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StringWriter output = new StringWriter();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(null, null, null)) {
            JavaCompiler.CompilationTask task = compiler.getTask(output, files, null, all, compiledClasses, files.getJavaFileObjects(sources));
            task.setProcessors(processors);
            assertTrue(task.call(), output.toString());
        }
        return output.toString();
    }

    Path metadata() {
        return dir.resolve("classes").resolve(EasyExtensionAnnotationProcessor.OUTPUT_PATH);
    }

    String json() throws Exception {
        return Files.readString(metadata());
    }

    Map<String, MetadataJson.Entry> entries() throws Exception {
        return MetadataJson.read(json());
    }
}
