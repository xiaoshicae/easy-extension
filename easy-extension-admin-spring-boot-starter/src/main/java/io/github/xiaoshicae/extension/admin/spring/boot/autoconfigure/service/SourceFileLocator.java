package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.List;

/**
 * Finds the source file of a class on disk, for applications run from an IDE or a build directory.
 */
final class SourceFileLocator {
    private static final Logger logger = LoggerFactory.getLogger(SourceFileLocator.class);
    private static final int MAX_WALK_DEPTH = 12;
    private static final List<String> SOURCE_ROOTS = List.of("src/main/java", "src/main/kotlin", "src");
    private static final List<String> PROJECT_ROOT_MARKERS =
            List.of("pom.xml", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts");

    private SourceFileLocator() {
    }

    /**
     * Looks in the module the class was compiled in, then in the working directory and its direct subdirectories.
     *
     * @return the content of the source file, or {@code null} if there is none
     */
    static String find(Class<?> clazz) {
        String file = clazz.getNestHost().getName().replace('.', '/') + ".java";
        Path workingDir = Path.of("").toAbsolutePath();

        Path classesDir = classesDir(clazz);
        String source = classesDir == null ? null : walkUp(classesDir, file);
        if (source == null) {
            source = walkUp(workingDir, file);
        }
        return source != null ? source : scanSubdirectories(workingDir, file);
    }

    private static Path classesDir(Class<?> clazz) {
        try {
            CodeSource codeSource = clazz.getProtectionDomain().getCodeSource();
            return codeSource == null || codeSource.getLocation() == null ? null : Path.of(codeSource.getLocation().toURI());
        } catch (Exception e) {
            // the jar:/nested: locations of packaged applications are not paths
            logger.debug("[Easy Extension] {} was not loaded from a directory: {}", clazz.getName(), e.toString());
            return null;
        }
    }

    /** Stops at the first project root, so that unrelated parent directories are never searched. */
    private static String walkUp(Path start, String file) {
        Path dir = start;
        for (int depth = 0; dir != null && depth < MAX_WALK_DEPTH; depth++) {
            String source = read(dir, file);
            if (source != null) {
                return source;
            }
            if (PROJECT_ROOT_MARKERS.stream().map(dir::resolve).anyMatch(Files::exists)) {
                return null;
            }
            dir = dir.getParent();
        }
        return null;
    }

    private static String scanSubdirectories(Path dir, String file) {
        try (DirectoryStream<Path> children = Files.newDirectoryStream(dir, Files::isDirectory)) {
            for (Path child : children) {
                String source = read(child, file);
                if (source != null) {
                    return source;
                }
            }
        } catch (IOException e) {
            logger.debug("[Easy Extension] cannot list {}: {}", dir, e.toString());
        }
        return null;
    }

    private static String read(Path dir, String file) {
        for (String root : SOURCE_ROOTS) {
            Path path = dir.resolve(root).resolve(file);
            if (Files.isRegularFile(path)) {
                try {
                    return Files.readString(path);
                } catch (IOException e) {
                    logger.debug("[Easy Extension] cannot read {}: {}", path, e.toString());
                }
            }
        }
        return null;
    }
}
