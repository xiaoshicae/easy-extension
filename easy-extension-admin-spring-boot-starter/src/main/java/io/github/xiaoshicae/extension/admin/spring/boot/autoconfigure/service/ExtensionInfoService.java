package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.AbilityInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.BusinessInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ClassInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ConfigInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.DefaultImplInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ExtensionPointInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.MatcherParamInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.ClassUtils;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.MetadataJsonReader;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.SourceCodeReader;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.catalog.ExtensionCatalog;
import io.github.xiaoshicae.extension.core.catalog.MountInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

/**
 * The {@link ExtensionCatalog} as the admin UI shows it, with sources and comments. Computed on first use and kept,
 * because the catalog never changes.
 */
public class ExtensionInfoService {
    private static final Logger logger = LoggerFactory.getLogger(ExtensionInfoService.class);
    private static final String POM_PROPERTIES =
            "/META-INF/maven/io.github.xiaoshicae/easy-extension-admin-spring-boot-starter/pom.properties";
    private static final String UNKNOWN_VERSION = "dev";

    private final ExtensionContext<?> context;
    private final EasyExtensionAdminConfigurationProperties properties;
    private final ClassInfoResolver classInfos;
    private Snapshot snapshot;

    private record Snapshot(List<ExtensionPointInfo> extensionPoints, List<AbilityInfo> abilities,
                            List<BusinessInfo> businesses, DefaultImplInfo defaultImplementations) {
    }

    public ExtensionInfoService(ExtensionContext<?> context, SourceCodeReader sourceCodeReader,
                                MetadataJsonReader metadataReader, EasyExtensionAdminConfigurationProperties properties) {
        this.context = context;
        this.properties = properties;
        this.classInfos = new ClassInfoResolver(sourceCodeReader, metadataReader);
    }

    public ConfigInfo getConfigInfo() {
        return new ConfigInfo(properties.getDocUrl(), frameworkVersion());
    }

    public synchronized MatcherParamInfo getMatcherParamInfo() {
        Class<?> type = context.catalog().matcherParamType();
        return new MatcherParamInfo(type == null ? null : classInfos.resolve(type));
    }

    public DefaultImplInfo getDefaultImplInfo() {
        return snapshot().defaultImplementations();
    }

    public List<ExtensionPointInfo> getAllExtensionPoints() {
        return snapshot().extensionPoints();
    }

    public List<AbilityInfo> getAllAbilities() {
        return snapshot().abilities();
    }

    public List<BusinessInfo> getAllBusiness() {
        return snapshot().businesses();
    }

    /**
     * Reads sources and comments again on the next request.
     */
    public synchronized void invalidateCache() {
        classInfos.clear();
        snapshot = null;
    }

    /**
     * @deprecated nothing is cached before the context is refreshed; use {@link #invalidateCache()}.
     */
    @Deprecated(since = "5.1.0", forRemoval = true)
    public void onContextRefreshed() {
        invalidateCache();
    }

    /** Under the same lock as {@link #invalidateCache()}: a refresh must not be undone by a computation it overtook. */
    private synchronized Snapshot snapshot() {
        if (snapshot == null) {
            ExtensionCatalog catalog = context.catalog();
            snapshot = new Snapshot(extensionPoints(catalog), abilities(catalog), businesses(catalog),
                    new DefaultImplInfo(catalog.defaultImplementations().stream()
                            .map(d -> classInfos.resolve(d.implementationClass())).toList()));
        }
        return snapshot;
    }

    private List<ExtensionPointInfo> extensionPoints(ExtensionCatalog catalog) {
        List<String> order = properties.getExtensionPointOrder() == null ? List.of() : properties.getExtensionPointOrder();
        return catalog.extensionPoints().stream()
                .map(point -> new ExtensionPointInfo(classInfos.resolve(point.type()), defaultImplCode(catalog, point.type()),
                        point.scenarios(), point.version()))
                .sorted(Comparator.comparingInt(point -> position(point.classInfo(), order)))
                .toList();
    }

    private String defaultImplCode(ExtensionCatalog catalog, Class<?> point) {
        return catalog.defaultImplementations().stream()
                .filter(d -> d.extensionPoints().contains(point))
                .findFirst()
                .map(d -> ClassUtils.transformSourceCodeWithInterface(classInfos.resolve(d.implementationClass()).sourceCode(),
                        d.implementationClass().getSimpleName(), point))
                .orElse("");
    }

    /** Position in the configured order, by simple or full name; what is not listed comes last. */
    private static int position(ClassInfo point, List<String> order) {
        int position = order.indexOf(point.name());
        if (position < 0) {
            position = order.indexOf(point.fullName());
        }
        return position < 0 ? Integer.MAX_VALUE : position;
    }

    private List<AbilityInfo> abilities(ExtensionCatalog catalog) {
        return catalog.abilities().stream()
                .map(a -> new AbilityInfo(a.code(), names(a.extensionPoints()), classInfos.resolve(a.implementationClass())))
                .toList();
    }

    /**
     * {@code priority} is the position in the resolution order of the business (0 = highest); the business itself sits
     * where {@code Self} is declared.
     */
    private List<BusinessInfo> businesses(ExtensionCatalog catalog) {
        List<BusinessInfo> result = new ArrayList<>();
        for (var business : catalog.businesses()) {
            int selfPosition = 0;
            List<BusinessInfo.UsedAbility> used = new ArrayList<>();
            List<MountInfo> mounts = business.mounts();
            for (int i = 0; i < mounts.size(); i++) {
                if (mounts.get(i).isSelf()) {
                    selfPosition = i;
                } else {
                    used.add(new BusinessInfo.UsedAbility(mounts.get(i).abilityCode(), i));
                }
            }
            result.add(new BusinessInfo(business.code(), selfPosition, used, names(business.extensionPoints()),
                    classInfos.resolve(business.implementationClass())));
        }
        return List.copyOf(result);
    }

    private static List<String> names(List<Class<?>> types) {
        return types.stream().map(Class::getName).toList();
    }

    private static String frameworkVersion() {
        try (InputStream in = ExtensionInfoService.class.getResourceAsStream(POM_PROPERTIES)) {
            if (in == null) {
                return UNKNOWN_VERSION;
            }
            Properties pom = new Properties();
            pom.load(in);
            return pom.getProperty("version", UNKNOWN_VERSION);
        } catch (IOException e) {
            logger.debug("[Easy Extension] cannot read {}", POM_PROPERTIES, e);
            return UNKNOWN_VERSION;
        }
    }
}
