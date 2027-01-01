package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.BusinessInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ClassInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.MetadataJsonReader.MetadataEntry;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.MetadataJsonReader;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.SourceCodeReader;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.annotation.Self;
import io.github.xiaoshicae.extension.core.definition.AbilityDefinition;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

public class ExtensionInfoServiceTest {

    @ExtensionPoint(scenarios = "shipping", version = 2)
    public interface Freight {
        int calc();
    }

    @DefaultImplementation
    public static class DefaultFreight implements Freight {
        public int calc() {
            return 8;
        }
    }

    @Ability(code = "ability.free")
    public static class Free implements Matcher<String>, Freight {
        public boolean match(String p) {
            return true;
        }

        public int calc() {
            return 0;
        }
    }

    @Business(code = "biz.retail", abilities = {Free.class, Self.class})
    public static class Retail implements Matcher<String>, Freight {
        public boolean match(String p) {
            return true;
        }

        public int calc() {
            return 5;
        }
    }

    private ExtensionInfoService service() {
        ExtensionContext<String> ctx = ExtensionContext.<String>builder()
                .extensionPoint(Freight.class)
                .defaultImplementation(new DefaultFreight())
                .ability(new Free())
                .business(new Retail())
                .build();
        return new ExtensionInfoService(ctx, new SourceCodeReader(new DefaultResourceLoader()),
                new MetadataJsonReader(), new EasyExtensionAdminConfigurationProperties());
    }

    @Test
    public void testCatalogIsMappedToAdminModel() {
        ExtensionInfoService service = service();

        var points = service.getAllExtensionPoints();
        assertEquals(1, points.size());
        assertEquals(Freight.class.getName(), points.get(0).id());
        assertEquals(2, points.get(0).version());
        assertEquals(List.of("shipping"), points.get(0).scenarios());

        assertEquals("ability.free", service.getAllAbilities().get(0).code());
        assertEquals(1, service.getDefaultImplInfo().classInfos().size());
        assertEquals(String.class.getName(), service.getMatcherParamInfo().classInfo().fullName());
    }

    @Test
    public void testPriorityIsPositionInResolutionOrder() {
        BusinessInfo retail = service().getAllBusiness().get(0);

        assertEquals("biz.retail", retail.code());
        assertEquals(1, retail.priority());
        assertEquals(1, retail.usedAbilities().size());
        assertEquals("ability.free", retail.usedAbilities().get(0).abilityCode());
        assertEquals(0, retail.usedAbilities().get(0).priority());
    }

    /** Does nothing but tell who it is. */
    public record Named(String name) implements Freight, Duty {
        @Override
        public int calc() {
            return 0;
        }

        @Override
        public String duty() {
            return name;
        }
    }

    @ExtensionPoint
    public interface Duty {
        String duty();
    }

    /** Every order of the abilities a and b and of Self, and with one or two of them left out. */
    private static List<List<String>> orders() {
        List<List<String>> orders = new ArrayList<>(List.of(List.of()));
        for (int i = 0; i < orders.size(); i++) {
            for (String next : List.of("a", "b", "self")) {
                if (!orders.get(i).contains(next)) {
                    orders.add(Stream.concat(orders.get(i).stream(), Stream.of(next)).toList());
                }
            }
        }
        return orders;
    }

    /** The page sorts by these numbers: it has to show what a request really gets. */
    @Test
    public void testThePrioritiesAreTheOrderInWhichImplementationsAreCalled() {
        assertEquals(16, orders().size());
        for (List<String> order : orders()) {
            BusinessDefinition<String> business = BusinessDefinition.of("biz", p -> true, new Named("biz"));
            order.forEach(mount -> {
                if (mount.equals("self")) {
                    business.self();
                } else {
                    business.ability(mount);
                }
            });
            ExtensionContext<String> ctx = ExtensionContext.<String>builder().extensionPoint(Duty.class, Freight.class)
                    .defaultImplementation(DefaultImplementationDefinition.of(new Named("default")))
                    .ability(AbilityDefinition.of("a", p -> true, new Named("a"))).ability(AbilityDefinition.of("b", p -> true, new Named("b")))
                    .business(business).build();
            BusinessInfo shown = new ExtensionInfoService(ctx, new SourceCodeReader(new DefaultResourceLoader()), new MetadataJsonReader(),
                    new EasyExtensionAdminConfigurationProperties()).getAllBusiness().get(0);

            Map<Integer, String> byPriority = new TreeMap<>(Map.of(shown.priority(), "biz"));
            shown.usedAbilities().forEach(used -> assertNull(byPriority.put(used.priority(), used.abilityCode()), "two with one priority: " + order));
            List<String> called = new ArrayList<>(byPriority.values());
            called.add("default");
            assertEquals(ctx.resolve("any").all(Duty.class).stream().map(Duty::duty).toList(), called, "declared as " + order);
        }
    }

    /** Records are common as matcher params. */
    public record Order(String id) {
    }

    @Test
    public void testSourceOfANestedTypeIsFoundInTheFileOfItsTopLevelClass() {
        var info = new ClassInfoResolver(new SourceCodeReader(new DefaultResourceLoader()), new MetadataJsonReader() {
            @Override
            public MetadataEntry findByQualifiedName(String qualifiedName) {
                assertEquals(Order.class.getCanonicalName(), qualifiedName);
                return null;
            }
        }).resolve(Order.class);

        // the test sources are not below src/main/java: declarations from reflection
        assertEquals("Order", info.name());
        assertTrue(info.sourceCode().contains("Order"), info.sourceCode());
    }

    /** What the admin shows for a class with this comment in its source. */
    private static String shown(String comment) {
        SourceCodeReader sources = new SourceCodeReader(new DefaultResourceLoader()) {
            @Override
            public String readSourceCode(Class<?> clazz) {
                return "package any;\n\n" + comment + "\npublic record Order(String id) {\n}\n";
            }
        };
        return new ClassInfoResolver(sources, new MetadataJsonReader()).resolve(Order.class).comment();
    }

    @Test
    public void testCommentsAreShownWithoutTheirMarkers() {
        assertEquals("Freight calculation.", shown("/** Freight calculation. */"));
        assertEquals("first\nsecond\nlast", shown("/**\n * first\n *\n * second\n * last */"));
        assertEquals("first\nlast", shown("/**\n * first\n * last\n **/"));
        assertEquals("no javadoc", shown("/* no javadoc */"));
        assertEquals("one line", shown("// one line"));
        assertEquals("2 * 3 / 4", shown("/** 2 * 3 / 4 */"));
    }

    /** What the admin shows for {@link Order}, given the entry of metadata.json and the source that is found elsewhere. */
    private static ClassInfo shown(MetadataEntry metadata, String source) {
        return new ClassInfoResolver(new SourceCodeReader(new DefaultResourceLoader()) {
            @Override
            public String readSourceCode(Class<?> clazz) {
                return source;
            }
        }, new MetadataJsonReader() {
            @Override
            public MetadataEntry findByQualifiedName(String qualifiedName) {
                return metadata;
            }
        }).resolve(Order.class);
    }

    @Test
    public void testTheSourceSeenByTheCompilerComesFirst() {
        String compiled = "/** Compiled. */ public record Order(String id) {}";
        String found = "/** Found. */ public record Order(String id, int version) {}";

        ClassInfo both = shown(new MetadataEntry("x.Order", compiled, "An order."), found);
        assertEquals(compiled, both.sourceCode());
        assertEquals("An order.", both.comment());
        assertEquals("Compiled.", shown(new MetadataEntry("x.Order", compiled, ""), found).comment());

        ClassInfo withoutSource = shown(new MetadataEntry("x.Order", "", "An order."), found);
        assertTrue(withoutSource.sourceCode().contains("int version"), withoutSource.sourceCode());
        assertEquals("An order.", withoutSource.comment());
        assertEquals("Found.", shown(new MetadataEntry("x.Order", "", ""), found).comment());
    }

    @Test
    public void testASourceTheParserDoesNotUnderstandIsShownAsItIs() {
        ClassInfo order = shown(null, "public record Order(String id) { syntax of the future }");
        assertEquals("public record Order(String id) { syntax of the future }", order.sourceCode());
        assertEquals("", order.comment());
    }

    public interface Documented {
        String find(String id);

        default String findAny() {
            return find("any");
        }
    }

    public interface Marker {
    }

    /** Without any source, the methods say at least something about the class. */
    @Test
    public void testAClassWithoutSourceIsDescribedByItsMethods() {
        var resolver = new ClassInfoResolver(new SourceCodeReader(new DefaultResourceLoader()), new MetadataJsonReader());
        assertEquals("定义了 1 个方法: find()", resolver.resolve(Documented.class).comment());
        assertEquals("", resolver.resolve(Marker.class).comment());
    }

    @TempDir
    Path dir;

    private void writeSource(String comment) throws Exception {
        Path file = dir.resolve(ExtensionInfoServiceTest.class.getName().replace('.', '/') + ".java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                class ExtensionInfoServiceTest {
                    /** %s */
                    interface Freight { int calc(); }

                    class DefaultFreight implements Freight, Other {
                        public int calc() { return 8; }
                        public void other() { }
                    }
                }
                """.formatted(comment));
    }

    @Test
    public void testSourcesAreCachedUntilTheyAreRefreshed() throws Exception {
        writeSource("first");
        ExtensionContext<String> ctx = ExtensionContext.<String>builder().extensionPoint(Freight.class)
                .defaultImplementation(new DefaultFreight()).build();
        try (URLClassLoader sources = new URLClassLoader(new URL[]{dir.toUri().toURL()}, null)) {
            var service = new ExtensionInfoService(ctx, new SourceCodeReader(new DefaultResourceLoader(sources)),
                    new MetadataJsonReader(), new EasyExtensionAdminConfigurationProperties());
            var freight = service.getAllExtensionPoints().get(0);
            assertEquals("first", freight.classInfo().comment());
            assertTrue(freight.defaultImplCode().contains("return 8;"), freight.defaultImplCode());
            assertFalse(freight.defaultImplCode().contains("other()"), "only what the extension point asks for: " + freight.defaultImplCode());

            writeSource("second");
            assertEquals("first", service.getAllExtensionPoints().get(0).classInfo().comment());
            service.invalidateCache();
            assertEquals("second", service.getAllExtensionPoints().get(0).classInfo().comment());
        }
    }

    /** The annotation processor writes the file anew when the application is built again. */
    @Test
    public void testARefreshReadsTheMetadataAgain() throws Exception {
        Path file = Files.createDirectories(dir.resolve("META-INF/easy-extension")).resolve("metadata.json");
        String entry = "{\"classes\": [{\"qualifiedName\": \"" + Freight.class.getCanonicalName() + "\", \"javadoc\": \"%s\"}]}";
        Files.writeString(file, entry.formatted("first"));
        ExtensionContext<String> ctx = ExtensionContext.<String>builder().extensionPoint(Freight.class)
                .defaultImplementation(new DefaultFreight()).build();
        try (URLClassLoader classes = new URLClassLoader(new URL[]{dir.toUri().toURL()}, null)) {
            MetadataJsonReader reader = new MetadataJsonReader();
            reader.load(new PathMatchingResourcePatternResolver(classes));
            var service = new ExtensionInfoService(ctx, new SourceCodeReader(new DefaultResourceLoader(classes)), reader,
                    new EasyExtensionAdminConfigurationProperties());
            assertEquals("first", service.getAllExtensionPoints().get(0).classInfo().comment());

            Files.writeString(file, entry.formatted("second"));
            assertEquals("first", service.getAllExtensionPoints().get(0).classInfo().comment());
            service.invalidateCache();
            assertEquals("second", service.getAllExtensionPoints().get(0).classInfo().comment());
        }
    }

    @Test
    public void testExtensionPointOrderAcceptsSimpleAndFullNames() {
        var properties = new EasyExtensionAdminConfigurationProperties();
        properties.setExtensionPointOrder(List.of("Second", First.class.getName()));
        ExtensionContext<String> ctx = ExtensionContext.<String>builder()
                .extensionPoint(Unlisted.class, First.class, Second.class).build();
        var service = new ExtensionInfoService(ctx, new SourceCodeReader(new DefaultResourceLoader()), new MetadataJsonReader(), properties);

        assertEquals(List.of("Second", "First", "Unlisted"),
                service.getAllExtensionPoints().stream().map(p -> p.classInfo().name()).toList());
    }

    @ExtensionPoint
    public interface Unlisted {
    }

    @ExtensionPoint
    public interface First {
    }

    @ExtensionPoint
    public interface Second {
    }
}
