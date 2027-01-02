package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.validation.annotation.Validated;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

public class ClassUtilsTest {
    @Test
    public void testClassInfoToString() throws Exception {
        String classInfo = ClassUtils.classInfoToString(TypeInfoTestClass.class);
        String expectedClassInfo = """
                @ExtensionPoint
                class TypeInfoTestClass extends SClass {
                    private String a;
                                
                    private Integer b;
                                
                    private Double c;
                                
                    private int d;
                                
                    private List e;
                                
                    private TypeInfoClassPropertyTest propertyTest;
                                
                    @Value
                    DynamicNode dn;
                                
                    protected Object clone() {}
                                
                    public String code() {}
                                
                    @Value
                    @Validated
                    String X() {}
                                
                    public String XXX() {}
                                
                    private String XX() {}
                                
                    protected String XXXX() {}
                }
                """;
        assertTrue(classInfo.contains("@ExtensionPoint"));
        assertTrue(classInfo.contains("protected String XXXX() {}"));
    }


    interface Sized {
        int size();
    }

    interface Named extends Sized, Comparable<String> {
        String name(int index, String suffix);
    }

    abstract static class Parent {
    }

    public abstract static class Converter extends Parent implements Function<String, Integer>, Sized {
        protected final int base = 2;

        @Override
        public Integer apply(String text) {
            Supplier<Integer> parsed = () -> Integer.valueOf(text, base);
            return parsed.get();
        }
    }

    static class Empty {
    }

    @Test
    public void testDeclarationsLookLikeTheSource() {
        assertEquals("""
                public abstract class Converter extends Parent implements Function, Sized {
                    protected final int base;

                    public Integer apply(String %s) {}
                }
                """.formatted(nameOfTheFirstParameter(Converter.class, "apply")), ClassUtils.classInfoToString(Converter.class),
                "without the bridge method and the body of the lambda");
        assertEquals("""
                interface Named extends Sized, Comparable {
                    String name(int %s, String %s);
                }
                """.formatted(nameOfTheFirstParameter(Named.class, "name"), Named.class.getDeclaredMethods()[0].getParameters()[1].getName()),
                ClassUtils.classInfoToString(Named.class));
        assertEquals("class Empty {\n}\n", ClassUtils.classInfoToString(Empty.class));
    }

    /** As compiled: {@code arg0} without the {@code -parameters} option. */
    private static String nameOfTheFirstParameter(Class<?> type, String method) {
        return Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().equals(method) && !m.isSynthetic())
                .findFirst().orElseThrow().getParameters()[0].getName();
    }

    @Test
    @SuppressWarnings("removal")
    public void testResolveClassWithAnn() throws Exception {
        Class<?> clazz = ClassUtils.resolveClassWithAnn(TypeInfoTestClass.class, Ability.class);
        assertNull(clazz);

        clazz = ClassUtils.resolveClassWithAnn(MyBusiness.class, Business.class);
        assertEquals(clazz, MyBusiness.class);

        clazz = ClassUtils.resolveClassWithAnn(MyBusiness1.class, Business.class);
        assertEquals(clazz, MyBusiness.class);
    }

    @Test
    public void testParseClassInfo() {
        ClassUtils.ClassInfoResult result = ClassUtils.parseClassInfo(fileContent);
        assertNotNull(result);
        assertFalse(result.getSourceCode().isEmpty());
        assertFalse(result.getComment().isEmpty());
        assertTrue(result.getComment().contains("扩展点的默认实现"));
    }

    @Test
    public void testParseClassInfoEmpty() {
        ClassUtils.ClassInfoResult result = ClassUtils.parseClassInfo("");
        assertNotNull(result);
        assertEquals("", result.getSourceCode());
        assertEquals("", result.getComment());
    }

    @Test
    public void testTransformSourceCodeWithInterface() {
        String s = ClassUtils.transformSourceCodeWithInterface(fileContent, Extension1.class);
        assertNotNull(s);
        assertFalse(s.isEmpty());
        assertTrue(s.contains("ext1DoSomeThing"));
    }

    @Test
    @SuppressWarnings("removal")
    public void testGetClassAndCommentDeprecated() {
        assertEquals(ClassUtils.parseClassInfo(fileContent).getSourceCode(), ClassUtils.getClass(fileContent));
        assertEquals(ClassUtils.parseClassInfo(fileContent).getComment(), ClassUtils.getClassComment(fileContent));
    }

    @Test
    public void testParseJava21Source() {
        ClassUtils.ClassInfoResult result = ClassUtils.parseClassInfo("""
                /** modern */
                public class Modern {
                    record Point(int x) {}
                    String text = \"""
                        block\""";
                    int x(Object o) {
                        return switch (o) { case Point(int x) when x > 1 -> x; default -> 0; };
                    }
                }
                """);
        assertTrue(result.getComment().contains("modern"));
        assertTrue(result.getSourceCode().contains("record Point"));
    }

    @Test
    public void testParseTypeByName() {
        String source = "/** outer */ public class Outer { /** nested */ record Nested(int x) {} } /** hidden */ class Hidden {}";
        assertTrue(ClassUtils.parseClassInfo(source).getComment().contains("outer"));
        assertTrue(ClassUtils.parseClassInfo(source, "Nested").getComment().contains("nested"));
        assertTrue(ClassUtils.parseClassInfo(source, "Hidden").getComment().contains("hidden"));
        assertEquals("", ClassUtils.parseClassInfo(source, "Missing").getSourceCode());
    }

    @Test
    public void testATypeMayBeNamedInFull() {
        String source = """
                package x;
                class A { /** first */ class Same {} class B { /** second */ class Same {} } }
                /** third */ class Same {}
                """;
        for (String[] expected : new String[][]{{"x.A.Same", "first"}, {"x.A.B.Same", "second"}, {"x.Same", "third"}, {"Same", "first"}}) {
            assertTrue(ClassUtils.parseClassInfo(source, expected[0]).getComment().contains(expected[1]), expected[0]);
        }
        // metadata.json has the declaration only, without the file around it
        assertTrue(ClassUtils.parseClassInfo("/** alone */ class Same { class Inner {} }", "x.A.Same").getComment().contains("alone"));
    }

    /** The code has been compiled, so it is right, whatever the parser thinks of it. */
    @Test
    public void testSourceOfAnyVersionIsShown() {
        for (String[] method : new String[][]{
                {"switch that yields a value", "int put(String s) { return switch (s) { case \"a\" -> { int x = 1; yield x * 2; } default -> 10; }; }", "yield x * 2;"},
                {"unnamed variable of Java 22", "void put(String s) { try { s.length(); } catch (Exception _) { } }", "catch (Exception _)"}}) {
            String source = "/** prices */ public class Impl implements Put<String>, Runnable { public " + method[1] + " public void run() { } }";
            assertTrue(ClassUtils.parseClassInfo(source, "Impl").getComment().contains("prices"), method[0]);
            String kept = ClassUtils.transformSourceCodeWithInterface(source, "Impl", Put.class);
            assertTrue(kept.contains(method[2]) && !kept.contains("run()"), method[0] + ": " + kept);
        }
        assertEquals("", ClassUtils.parseClassInfo("public class Impl { int x( { } }").getSourceCode(), "no Java of any version");
    }

    interface Generic<T> {
        void list(List<String> names);

        void array(int[] ids, String... names);

        void typed(T value);

        void overloaded(String value);
    }

    @Test
    public void testMethodsWithGenericParametersAreKept() {
        String kept = ClassUtils.transformSourceCodeWithInterface("""
                public class Impl implements Generic<Integer>, Other {
                    private int field;
                    public void list(java.util.List<String> names) {}
                    public void array(int[] ids, String... names) {}
                    public void typed(Integer value) {}
                    public void overloaded(String value) {}
                    public void overloaded(Integer value) {}
                    public void other() {}
                }
                """, Generic.class);
        assertTrue(kept.contains("void list("), kept);
        assertTrue(kept.contains("void array("), kept);
        assertTrue(kept.contains("void typed("), kept);
        assertTrue(kept.contains("void overloaded(String"), kept);
        assertFalse(kept.contains("void overloaded(Integer"), kept);
        assertFalse(kept.contains("other"), kept);
        assertFalse(kept.contains("Other"), kept);
        assertFalse(kept.contains("field"), kept);
    }

    interface Put<T> {
        void put(T value);
    }

    @Test
    public void testWhatDoesNotBelongToTheInterfaceIsLeftOut() {
        String kept = ClassUtils.transformSourceCodeWithInterface("""
                public class Impl implements PutOfStrings {
                    public void put(String value) {}
                    public void put(String key, String value) {}
                    void put(Integer value) {}
                    enum Helper { ONE }
                }
                """, Put.class);
        assertFalse(kept.contains("Helper"), kept);
        assertTrue(kept.contains("implements PutOfStrings"), "the interface may be inherited from this one: " + kept);
        assertTrue(kept.contains("void put(String value)"), kept);
        assertFalse(kept.contains("String key"), kept);
        assertFalse(kept.contains("Integer"), "not public, so no implementation: " + kept);
        assertEquals("", ClassUtils.transformSourceCodeWithInterface("no java", Put.class));
    }

    /** The parser does not count them to the class if there is an empty line, or to the method if there is another comment. */
    @Test
    public void testCommentsStayWithWhatTheyDescribe() {
        String source = """
                package x;

                /** Who pays, and how much. */

                // reviewed in 2026
                public class Impl implements Put<String>, Runnable {
                    // ---- the price

                    /** Rounded. */
                    // to cents
                    public void put(String value) { }

                    /** Nightly. */
                    public void run() { }
                }
                """;
        Map<Class<?>, String> kept = ClassUtils.transformSourceCodeWithInterfaces(source, "x.Impl", List.of(Put.class, Runnable.class, Put.class, Object.class));
        assertEquals("""
                /**
                 * Who pays, and how much.
                 */
                // reviewed in 2026
                public class Impl implements Put<String> {

                    // ---- the price
                    /**
                     * Rounded.
                     */
                    // to cents
                    public void put(String value) {
                    }
                }""", kept.get(Put.class));
        String runnable = kept.get(Runnable.class);
        assertTrue(runnable.contains("Who pays") && runnable.contains("class Impl implements Runnable {") && runnable.contains("Nightly."), runnable);
        assertFalse(runnable.contains("put("), runnable);
        assertTrue(kept.get(Object.class).contains("implements Put<String>, Runnable"), "not named, so one of them may extend it: " + kept.get(Object.class));
    }

    enum Size {
        SMALL, LARGE
    }

    /** E.g. {@code $VALUES} of an enum. */
    @Test
    public void testWhatTheCompilerAddsIsNotShown() {
        assertFalse(ClassUtils.classInfoToString(Size.class).contains("$"), ClassUtils.classInfoToString(Size.class));
    }

    @Test
    public void testATypeWithNothingButMethods() {
        assertEquals("""
                interface Put {
                    void put(Object arg0);
                }
                """, ClassUtils.classInfoToString(Put.class));
    }

    static class Annotated {
        @Value("1")
        int field;

        @Value("2")
        void method() {
        }
    }

    @Test
    public void testAnnotationsAreShown() {
        assertEquals("""
                class Annotated {
                    @Value("1")
                    int field;

                    @Value("2")
                    void method() {}
                }
                """, ClassUtils.classInfoToString(Annotated.class));
    }

    private String fileContent = """
            package io.github.xiaoshicae.extension.sample.complex.extpoint;
                        
            import io.github.xiaoshicae.extension.core.annotation.ExtensionPointDefaultImplementation;
                        
                        
            /**
             * 扩展点的默认实现(必须实现所有的扩展点)，必须标注@ExtensionPointDefaultImplementation
             */
            @ExtensionPointDefaultImplementation
            public class ExtDefaultImpl implements Extension1,  Extension2, Extension3 {
                private String s;
                private Integer i;
                
                /**
                 *
                 * hhhh
                 *
                 */
                @Override
                public String ext1DoSomeThing(String p, Integer p1, Integer p2) {
                    class InnerMethodClass {}
                    
                    if (p=="") {
                        return "hhhh";
                    }
                    return "default ext1DoSomeThing " + p;
                }
                      
                // 哈哈哈        
                @Override
                public String ext2DoSomeThing() {
                    return "default ext2DoSomeThing";
                }
                        
                @Override
                public void ext3DoSomeThing(Boolean b) {
                    return 0;
                }
                
                class InnerClass {}
                
                private String xxx() {}
            }
                        
            class OuterClass {
                        
            }            
            """;
}

class SClass {

}

@ExtensionPoint
class TypeInfoTestClass extends SClass {
    private String a;
    private Integer b;
    private Double c;
    private int d;
    private List<?> e;
    private TypeInfoClassPropertyTest propertyTest;

    @Value("123")
    DynamicNode dn;

    public TypeInfoTestClass() {
    }

    @Value("123")
    @Validated
    String X() {
        return "123";
    }

    private String XX() {
        return "123";
    }

    protected String XXXX() {
        return "123";
    }

    public String XXX() {
        return "123";
    }


    @Override
    protected Object clone() throws CloneNotSupportedException {
        return super.clone();
    }
}


@Ability(code = "")
@Business(code = "")
class TypeInfoClassPropertyTest {
    private String aa;
    private Integer bb;
    private Double cc;
    private int dd;

    List<TypeInfoClassPropertyTest> propertyTests;
}

@Business(code = "code")
class MyBusiness {
}

class MyBusiness1 extends MyBusiness {
}


/**
 * 扩展点，必须标注@ExtensionPoint
 */
@ExtensionPoint
 interface Extension1 {
    String ext1DoSomeThing(String p, Integer p1, Integer p2);
}
