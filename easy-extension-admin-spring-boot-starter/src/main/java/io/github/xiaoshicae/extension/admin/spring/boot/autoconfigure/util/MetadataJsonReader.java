package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sources and Javadoc that easy-extension-annotation-processor extracted at compile time: reads every
 * {@code META-INF/easy-extension/metadata.json} on the classpath.
 */
public class MetadataJsonReader {
    private static final Logger logger = LoggerFactory.getLogger(MetadataJsonReader.class);
    private static final String METADATA_PATTERN = "classpath*:META-INF/easy-extension/metadata.json";
    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private volatile Map<String, MetadataEntry> entries = Map.of();
    private ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

    /**
     * Loads all metadata files the resolver finds. A file that cannot be read is skipped with a warning.
     */
    public void load(ResourcePatternResolver resolver) {
        this.resolver = resolver;
        Map<String, MetadataEntry> result = new LinkedHashMap<>();
        try {
            for (Resource resource : resolver.getResources(METADATA_PATTERN)) {
                read(resource, result);
            }
        } catch (IOException e) {
            logger.warn("[Easy Extension] failed to look up metadata.json on the classpath", e);
        }
        this.entries = result;
        logger.info("[Easy Extension] loaded the metadata of {} classes from metadata.json", result.size());
    }

    /**
     * Loads the files again, from where they were loaded last.
     */
    public void reload() {
        load(resolver);
    }

    /**
     * @param qualifiedName class name; nested classes are separated by a dot, as in the source
     * @return the metadata, or {@code null} if there is none for the class
     */
    public MetadataEntry findByQualifiedName(String qualifiedName) {
        return qualifiedName == null ? null : entries.get(qualifiedName);
    }

    private static void read(Resource resource, Map<String, MetadataEntry> target) {
        try (InputStream in = resource.getInputStream()) {
            MetadataFile file = JSON.readValue(in, MetadataFile.class);
            if (file.classes() == null) {
                return;
            }
            for (ClassNode node : file.classes()) {
                if (node != null && node.qualifiedName() != null) {
                    // of two classes with the same name, the first one on the classpath is the one that is loaded
                    target.putIfAbsent(node.qualifiedName(), new MetadataEntry(node.qualifiedName(),
                            node.sourceCode() == null ? "" : node.sourceCode(), node.javadoc() == null ? "" : node.javadoc()));
                }
            }
        } catch (Exception e) {
            logger.warn("[Easy Extension] failed to read {}", resource, e);
        }
    }

    private record MetadataFile(List<ClassNode> classes) {
    }

    private record ClassNode(String qualifiedName, String sourceCode, String javadoc) {
    }

    public static class MetadataEntry {
        private final String qualifiedName;
        private final String sourceCode;
        private final String javadoc;

        public MetadataEntry(String qualifiedName, String sourceCode, String javadoc) {
            this.qualifiedName = qualifiedName;
            this.sourceCode = sourceCode;
            this.javadoc = javadoc;
        }

        public String getQualifiedName() {
            return qualifiedName;
        }

        public String getSourceCode() {
            return sourceCode;
        }

        public String getJavadoc() {
            return javadoc;
        }
    }
}
