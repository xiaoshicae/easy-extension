package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.service;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.ExtensionPointInfo;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.properties.EasyExtensionAdminConfigurationProperties;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.MetadataJsonReader;
import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util.SourceCodeReader;
import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.core.ExtensionContextBuilder;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** The code that the admin shows next to an extension point: what its default implementation does for it. */
public class ShownDefaultImplementationTest {
    private static final String SOURCE = """
            package %s;
            public class ShownDefaultImplementationTest {
                private static final String UNRELATED = "only the file knows this";
                public interface Domestic {
                    class Standard implements Freight { public int calc(String order) { return 8; } }
                }
                public interface Overseas {
                    class Standard implements Duty { public int duty(String order) { return 99; } }
                }
                public static class Everything implements Freight, Duty {
                    private int field;
                    public int calc(String order) { return 1; }
                    public int duty(String order) { return 2; }
                }
            }
            """.formatted(ShownDefaultImplementationTest.class.getPackageName());

    @ExtensionPoint
    public interface Freight {
        int calc(String order);
    }

    @ExtensionPoint
    public interface Duty {
        int duty(String order);
    }

    public interface Domestic {
        @DefaultImplementation
        class Standard implements Freight {
            @Override
            public int calc(String order) {
                return 8;
            }
        }
    }

    public interface Overseas {
        @DefaultImplementation
        class Standard implements Duty {
            @Override
            public int duty(String order) {
                return 99;
            }
        }
    }

    @DefaultImplementation
    public static class Everything implements Freight, Duty {
        @Override
        public int calc(String order) {
            return 1;
        }

        @Override
        public int duty(String order) {
            return 2;
        }
    }

    private static ExtensionInfoService service(ExtensionContextBuilder<String> builder, String source) {
        return service(builder, clazz -> source);
    }

    private static ExtensionInfoService service(ExtensionContextBuilder<String> builder, Function<Class<?>, String> sources) {
        return new ExtensionInfoService(builder.build(), new SourceCodeReader(new DefaultResourceLoader()) {
            @Override
            public String readSourceCode(Class<?> clazz) {
                return sources.apply(clazz);
            }
        }, new MetadataJsonReader(), new EasyExtensionAdminConfigurationProperties());
    }

    private static Map<String, String> codes(ExtensionInfoService service) {
        return service.getAllExtensionPoints().stream()
                .collect(Collectors.toMap(point -> point.classInfo().name(), ExtensionPointInfo::defaultImplCode));
    }

    private static void assertContains(String expected, String actual) {
        assertTrue(actual.contains(expected), actual);
    }

    @Test
    public void testClassesWithTheSameSimpleNameInOneFile() {
        Map<String, String> codes = codes(service(ExtensionContext.<String>builder().extensionPoint(Freight.class, Duty.class)
                .defaultImplementation(new Domestic.Standard()).defaultImplementation(new Overseas.Standard()), SOURCE));
        assertContains("return 8;", codes.get("Freight"));
        assertContains("return 99;", codes.get("Duty"));
    }

    @Test
    public void testOneClassForSeveralExtensionPoints() {
        Map<String, String> codes = codes(service(ExtensionContext.<String>builder().extensionPoint(Freight.class, Duty.class)
                .defaultImplementation(new Everything()), SOURCE));
        for (String[] expected : new String[][]{{"Freight", "return 1;", "return 2;"}, {"Duty", "return 2;", "return 1;"}}) {
            String code = codes.get(expected[0]);
            assertContains("class Everything implements " + expected[0] + " {", code);
            assertContains(expected[1], code);
            assertFalse(code.contains(expected[2]), code);
            assertFalse(code.contains("field"), code);
        }
    }

    /** The file of a lambda or an anonymous class is that of the class around it, which may be a whole configuration. */
    @Test
    public void testADefaultImplementationWithoutAClassOfItsOwn() {
        Freight lambda = order -> 10;
        Freight anonymous = new Freight() {
            @Override
            public int calc(String order) {
                return 10;
            }
        };
        for (Freight freight : new Freight[]{lambda, anonymous}) {
            for (String source : new String[]{SOURCE, ""}) {
                ExtensionInfoService service = service(ExtensionContext.<String>builder().extensionPoint(Freight.class)
                        .defaultImplementation(DefaultImplementationDefinition.of(freight)), source);
                String code = codes(service).get("Freight");
                assertContains("implements Freight {", code);
                assertContains("public int calc(String ", code);
                assertContains("class ShownDefaultImplementationTest$", code);
                var shown = service.getDefaultImplInfo().classInfos().get(0);
                assertFalse(shown.sourceCode().contains("UNRELATED"), shown.sourceCode());
                assertTrue(shown.name().startsWith("ShownDefaultImplementationTest$"), shown.name());
            }
        }
    }

    /** Compiled by a newer Java version than JavaParser validates. */
    @Test
    public void testUnnamedVariables() {
        String java22 = """
                public static class Everything implements Freight, Duty {
                    public int calc(String order) {
                        try { return Integer.parseInt(order); } catch (NumberFormatException _) { return 8; }
                    }
                    public int duty(String order) { return 2; }
                }
                """;
        String code = codes(service(ExtensionContext.<String>builder().extensionPoint(Freight.class, Duty.class)
                .defaultImplementation(new Everything()), java22)).get("Freight");
        assertContains("catch (NumberFormatException _)", code);
        assertFalse(code.contains("duty"), code);
    }

    @Test
    public void testASourceThatCannotBeParsedIsShownAsItIs() {
        // of the second one the parser understands everything but one statement, which it would replace with ???
        for (String newer : List.of("public class Everything implements Freight, Duty { syntax of the future }",
                "public class Everything implements Freight, Duty { public int calc(String order) { match order { } return 1; } }")) {
            Map<String, String> codes = codes(service(ExtensionContext.<String>builder().extensionPoint(Freight.class, Duty.class)
                    .defaultImplementation(new Everything()), newer));
            assertEquals(Map.of("Freight", newer, "Duty", newer), codes);
        }
    }

    /** Generated code, say: JavaParser follows such a chain recursively, and then the page showed nothing at all. */
    @Test
    public void testAClassThatIsTooDeepForTheParserHidesNothingElse() {
        String deep = "public class Standard implements Freight { public int calc(String order) { return rules()" + "\n.add(1)".repeat(20_000) + "; } }";
        ExtensionInfoService service = service(ExtensionContext.<String>builder().extensionPoint(Freight.class, Duty.class)
                .defaultImplementation(new Domestic.Standard()).defaultImplementation(new Overseas.Standard()),
                clazz -> clazz == Domestic.Standard.class ? deep : SOURCE);
        Map<String, String> codes = codes(service);
        assertEquals(deep, codes.get("Freight"));
        assertContains("return 99;", codes.get("Duty"));
        assertEquals(deep, service.getDefaultImplInfo().classInfos().get(0).sourceCode());
    }

    @Test
    public void testAnExtensionPointWithoutADefaultImplementation() {
        assertEquals(Map.of("Hook", ""), codes(service(ExtensionContext.<String>builder().extensionPoint(Hook.class), SOURCE)));
    }

    @ExtensionPoint
    public interface Hook {
        void done();
    }

    /** One class for a hundred extension points is parsed once, not a hundred times. */
    @Test
    public void testTheSourceIsReadOnce() {
        Map<Class<?>, AtomicInteger> reads = new HashMap<>();
        var resolver = new ClassInfoResolver(new SourceCodeReader(new DefaultResourceLoader()) {
            @Override
            public String readSourceCode(Class<?> clazz) {
                reads.computeIfAbsent(clazz, c -> new AtomicInteger()).incrementAndGet();
                return SOURCE;
            }
        }, new MetadataJsonReader());
        assertSame(resolver.resolve(Everything.class), resolver.resolve(Everything.class));
        assertEquals(1, reads.get(Everything.class).get());
    }
}
