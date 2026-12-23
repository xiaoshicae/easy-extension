package io.github.xiaoshicae.extension.processor;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Finds a source file on disk, for compilers without the Trees API. The admin module has the same lookup for running
 * applications; the two share no module that both could depend on.
 */
final class SourceFileLocator {
    private static final int MAX_WALK_DEPTH = 12;
    private static final List<String> SOURCE_ROOTS = List.of("src/main/java", "src/main/kotlin", "src");
    private static final List<String> PROJECT_ROOT_MARKERS =
            List.of("pom.xml", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts");

    private SourceFileLocator() {
    }

    /**
     * @param classOutput where the classes are written, or {@code null} if unknown
     * @param file        path of the file below a source root
     * @return the content, or {@code null} if there is no such file
     */
    static String find(Path classOutput, String file) {
        Path workingDir = Path.of("").toAbsolutePath();
        String source = classOutput == null ? null : walkUp(classOutput, file);
        if (source == null) {
            source = walkUp(workingDir, file);
        }
        return source != null ? source : scanSubdirectories(workingDir, file);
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
            return null; // the caller reports that the source was not found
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
                    return null; // the caller reports that the source was not found
                }
            }
        }
        return null;
    }
}
