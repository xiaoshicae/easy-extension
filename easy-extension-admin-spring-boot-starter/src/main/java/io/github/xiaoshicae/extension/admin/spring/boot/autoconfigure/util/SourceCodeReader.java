package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads sources that are on the classpath, typically from a {@code sources.jar}. A nested class is found in the file of
 * its top-level class.
 */
public class SourceCodeReader {
    private static final Logger logger = LoggerFactory.getLogger(SourceCodeReader.class);

    private static final String SEARCH_PATH_PREFIX = "classpath:";
    private static final String SOURCE_FILE_SUFFIX = ".java";
    private final Map<String, String> sourceCodeCache = new ConcurrentHashMap<>();

    private final ResourceLoader resourceLoader;

    public SourceCodeReader(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    /**
     * Clear the source code cache. Called when caches need to be invalidated.
     */
    public void clearCache() {
        sourceCodeCache.clear();
    }

    public String readSourceCode(Class<?> clazz) {
        String sourceCodePath = clazz.getNestHost().getName().replace('.', '/') + SOURCE_FILE_SUFFIX;
        String searchPath = SEARCH_PATH_PREFIX + sourceCodePath;

        String sourceCode = sourceCodeCache.get(searchPath);
        if (sourceCode != null) {
            return sourceCode;
        }

        Resource resource = resourceLoader.getResource(searchPath);
        try {
            sourceCode = resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            logger.debug("Easy Extension Admin readSourceCode failed, resource not found, searchPath: {}, maybe your pom.xml should include ${{your-dependency}}-sources.jar", searchPath);
            sourceCode = "";
        }

        sourceCodeCache.put(searchPath, sourceCode);
        return sourceCode;
    }
}
