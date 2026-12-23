package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.validation.annotation.Validated;

import java.util.List;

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
        String classStr = ClassUtils.getClass(fileContent);
        assertNotNull(classStr);
        
        String comment = ClassUtils.getClassComment(fileContent);
        assertNotNull(comment);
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
