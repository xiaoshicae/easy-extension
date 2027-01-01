package io.github.xiaoshicae.extension.processor;

import com.sun.source.util.Trees;
import com.sun.source.util.TreePath;
import com.sun.source.tree.CompilationUnitTree;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.FilerException;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 编译期注解处理器，自动提取 Javadoc 和源码生成 metadata.json。
 * <p>
 * 用户在编译时引入此处理器后，每个模块编译产物中会包含
 * {@code META-INF/easy-extension/metadata.json}，运行时 admin 模块
 * 读取该文件即可获得完整的源码和注释，无需依赖 sources.jar。
 * </p>
 */
@SupportedAnnotationTypes("*") // also runs when no annotated class is left, to drop the last entries
public class EasyExtensionAnnotationProcessor extends AbstractProcessor {

    static final String OUTPUT_PATH = "META-INF/easy-extension/metadata.json";
    static final String METADATA_VERSION = "2.0";

    private static final String ANNOTATION_PACKAGE = "io.github.xiaoshicae.extension.core.annotation.";
    private static final Set<String> ANNOTATIONS = Set.of(ANNOTATION_PACKAGE + "ExtensionPoint", ANNOTATION_PACKAGE + "Ability",
            ANNOTATION_PACKAGE + "Business", ANNOTATION_PACKAGE + "DefaultImplementation");

    private final Map<String, ClassMetadata> collected = new LinkedHashMap<>();
    private boolean written = false;
    private Trees trees;
    private boolean treesUnavailableWarned = false;

    /** Nothing here depends on the language level, so newer compilers need no warning. */
    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (roundEnv.processingOver()) {
            if (!written) {
                writeMetadataFile();
                written = true;
            }
            return false;
        }

        // sorted: a class with two of the annotations has one entry, and it must be the same in every build
        List<? extends TypeElement> ours = annotations.stream()
                .filter(annotation -> ANNOTATIONS.contains(annotation.getQualifiedName().toString()))
                .sorted(Comparator.comparing(annotation -> annotation.getQualifiedName().toString())).toList();
        for (TypeElement annotation : ours) {
            for (Element element : roundEnv.getElementsAnnotatedWith(annotation)) {
                if (element instanceof TypeElement typeElement) {
                    processAnnotatedType(typeElement, annotation);
                }
            }
        }

        // never true: once every annotation is claimed, javac does not run the processors behind this one, e.g. Lombok
        return false;
    }

    private void initTrees() {
        if (trees == null && !treesUnavailableWarned) {
            try {
                trees = Trees.instance(processingEnv);
            } catch (Exception | LinkageError e) {
                // Trees API is only available under javac (com.sun.source.*). Ecj, some incremental
                // Gradle builds, or non-javac compilers will miss it. Promote to WARNING so users
                // know that Admin UI will show empty source code for their @ExtensionPoint classes.
                processingEnv.getMessager().printMessage(Diagnostic.Kind.WARNING,
                        "[easy-extension] Trees API not available (compiler: "
                                + System.getProperty("java.vendor") + "). "
                                + "Source code extraction will be skipped; the Admin UI will display "
                                + "empty source for extension points. This is harmless at runtime. "
                                + "If source display matters, build with javac (Maven default) or "
                                + "publish sources.jar as a fallback. Cause: " + e.getMessage());
                treesUnavailableWarned = true;
            }
        }
    }

    private void processAnnotatedType(TypeElement typeElement, TypeElement annotation) {
        String className = typeElement.getSimpleName().toString();
        String qualifiedName = typeElement.getQualifiedName().toString();
        if (collected.containsKey(qualifiedName)) {
            return;
        }
        String annotationType = annotation.getSimpleName().toString();

        String javadoc = extractJavadoc(typeElement);
        String sourceCode = extractSourceCode(typeElement);
        Map<String, Object> attributes = extractAnnotationAttributes(typeElement, annotation);

        collected.put(qualifiedName, new ClassMetadata(
                className, qualifiedName, annotationType,
                sourceCode, javadoc, attributes
        ));

        processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE,
                "[easy-extension] Processed: " + qualifiedName);
    }

    private static String topLevelName(TypeElement type) {
        Element element = type;
        while (element.getEnclosingElement() instanceof TypeElement enclosing) {
            element = enclosing;
        }
        return ((TypeElement) element).getQualifiedName().toString();
    }

    private String extractJavadoc(TypeElement element) {
        String docComment = processingEnv.getElementUtils().getDocComment(element);
        return docComment != null ? docComment.strip() : "";
    }

    private String extractSourceCode(TypeElement typeElement) {
        initTrees();
        // Step 1: Trees API (javac only — full original source with comments & formatting)
        if (trees != null) {
            try {
                TreePath path = trees.getPath(typeElement);
                if (path != null) {
                    CompilationUnitTree cu = path.getCompilationUnit();
                    return cu.getSourceFile().getCharContent(true).toString();
                }
            } catch (IOException e) {
                processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE,
                        "[easy-extension] cannot read the source of " + typeElement.getQualifiedName() + ": " + e);
            }
        }

        String qualifiedName = typeElement.getQualifiedName().toString();
        String relativePath = topLevelName(typeElement).replace('.', '/') + ".java";

        // Step 2: the source file on disk
        String content = SourceFileLocator.find(resolveClassOutputDir(), relativePath);
        if (content != null) {
            return content;
        }

        // Step 3: not found — runtime will attempt file system fallback
        processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE,
                "[easy-extension] Source file not found for " + qualifiedName
                        + " — runtime will attempt file system lookup");
        return "";
    }

    /**
     * Derive the CLASS_OUTPUT directory by asking Filer for the URI of where our
     * own output resource would live, then trimming the {@link #OUTPUT_PATH} suffix.
     * Avoids creating/deleting a probe resource.
     */
    private Path resolveClassOutputDir() {
        try {
            FileObject probe = processingEnv.getFiler().getResource(
                    StandardLocation.CLASS_OUTPUT, "", OUTPUT_PATH);
            Path metadataPath = Path.of(probe.toUri());
            // OUTPUT_PATH = "META-INF/easy-extension/metadata.json" — strip 3 segments
            Path p = metadataPath.getParent();
            for (int i = 0; i < 2 && p != null; i++) p = p.getParent();
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> extractAnnotationAttributes(TypeElement typeElement, TypeElement annotationType) {
        Map<String, Object> result = new LinkedHashMap<>();

        for (AnnotationMirror mirror : typeElement.getAnnotationMirrors()) {
            if (mirror.getAnnotationType().asElement().equals(annotationType)) {
                Map<? extends ExecutableElement, ? extends AnnotationValue> values =
                        processingEnv.getElementUtils().getElementValuesWithDefaults(mirror);

                for (var entry : values.entrySet()) {
                    String key = entry.getKey().getSimpleName().toString();
                    Object value = convertAnnotationValue(entry.getValue());
                    result.put(key, value);
                }
                break;
            }
        }
        return result;
    }

    private Object convertAnnotationValue(AnnotationValue av) {
        Object value = av.getValue();
        if (value instanceof List<?> list) {
            return list.stream()
                    .map(item -> convertAnnotationValue((AnnotationValue) item))
                    .toList();
        }
        return value;
    }

    private void writeMetadataFile() {
        Map<String, MetadataJson.Entry> previous = readPrevious();
        boolean hadPrevious = !previous.isEmpty();
        // incremental builds: the source may be unavailable for a class whose previous entry still has it
        collected.replaceAll((name, m) -> {
            MetadataJson.Entry old = previous.get(name);
            return m.sourceCode().isEmpty() && old != null ? m.withSourceCode(old.sourceCode()) : m;
        });
        // ... and may recompile only some of the classes: keep the others, unless they are gone
        previous.keySet().removeAll(collected.keySet());
        previous.values().removeIf(old -> !isStillAnnotated(old.qualifiedName()));

        int total = collected.size() + previous.size();
        if (total == 0 && !hadPrevious) {
            return;
        }
        String json = MetadataJson.write(METADATA_VERSION, collected.values(), previous.values());
        try {
            FileObject resource = processingEnv.getFiler().createResource(StandardLocation.CLASS_OUTPUT, "", OUTPUT_PATH);
            // no Writer: it has the encoding of the sources, while the file is read as UTF-8
            try (OutputStream out = resource.openOutputStream()) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE,
                    "[easy-extension] Generated " + OUTPUT_PATH + " (" + total + " entries, "
                            + previous.size() + " kept from the previous build)");
        } catch (FilerException e) {
            // e.g. several modules in one run of javac: it does not know which one the file is for
            processingEnv.getMessager().printMessage(Diagnostic.Kind.WARNING,
                    "[easy-extension] " + OUTPUT_PATH + " is not written, so the admin may show no sources and comments "
                            + "of these classes: " + e.getMessage());
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR,
                    "[easy-extension] Failed to write " + OUTPUT_PATH + ": " + e.getMessage());
        }
    }

    private boolean isStillAnnotated(String qualifiedName) {
        TypeElement type = processingEnv.getElementUtils().getTypeElement(qualifiedName);
        return type != null && type.getAnnotationMirrors().stream()
                .map(mirror -> ((TypeElement) mirror.getAnnotationType().asElement()).getQualifiedName().toString())
                .anyMatch(ANNOTATIONS::contains);
    }

    private Map<String, MetadataJson.Entry> readPrevious() {
        try (InputStream in = processingEnv.getFiler().getResource(StandardLocation.CLASS_OUTPUT, "", OUTPUT_PATH).openInputStream()) {
            return MetadataJson.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new LinkedHashMap<>(); // the first build
        } catch (RuntimeException e) {
            processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE,
                    "[easy-extension] the existing " + OUTPUT_PATH + " is damaged and written from scratch: " + e);
            return new LinkedHashMap<>();
        }
    }
}
