package io.github.xiaoshicae.extension.core;

import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.catalog.MountInfo;
import io.github.xiaoshicae.extension.core.definition.AbilityDefinition;
import io.github.xiaoshicae.extension.core.definition.BusinessDefinition;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import io.github.xiaoshicae.extension.core.interfaces.Matcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AssemblyEdgeCasesTest {

    @ExtensionPoint
    public interface Parent {
        String parent();
    }

    @ExtensionPoint
    public interface Child extends Parent {
        String child();
    }

    @ExtensionPoint
    public interface OtherChild extends Parent {
    }

    @DefaultImplementation
    static class ParentDefault implements Parent {
        public String parent() {
            return "parent default";
        }
    }

    @DefaultImplementation
    static class ChildDefault implements Child {
        public String parent() {
            return "inherited";
        }

        public String child() {
            return "child default";
        }
    }

    @DefaultImplementation
    static class OtherChildDefault implements OtherChild {
        public String parent() {
            return "other";
        }
    }

    /** Stands for a class of an optional dependency. */
    public static class Pdf {
    }

    @ExtensionPoint
    public interface Report {
        String text();

        default void print(Pdf pdf) {
        }
    }

    @DefaultImplementation
    public static class PlainReport implements Report {
        public String text() {
            return "plain";
        }
    }

    /** The classes of this test once more, but without {@link Pdf}. */
    static class WithoutPdf extends ClassLoader {
        WithoutPdf() {
            super(AssemblyEdgeCasesTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(Pdf.class.getName())) {
                throw new ClassNotFoundException(name);
            }
            Class<?> loaded = findLoadedClass(name);
            return loaded != null || !name.startsWith(AssemblyEdgeCasesTest.class.getName()) ? super.loadClass(name, resolve) : define(name);
        }

        private Class<?> define(String name) {
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
                byte[] bytes = in.readAllBytes();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    static class IntegerMatcher implements Matcher<Integer> {
        public boolean match(Integer param) {
            return true;
        }
    }

    static class StringMatcher implements Matcher<String> {
        public boolean match(String param) {
            return true;
        }
    }

    private static ExtensionContextBuilder<Object> points(Class<?>... points) {
        return ExtensionContext.builder().strict(false).extensionPoint(points);
    }

    private static void assertRegistrationError(String message, Executable executable) {
        assertEquals(message, assertThrows(RegistrationException.class, executable).getMessage());
    }

    @Test
    public void testParentKeepsItsOwnDefaultWhateverTheOrder() {
        for (List<Object> order : List.of(List.<Object>of(new ParentDefault(), new ChildDefault()),
                List.<Object>of(new ChildDefault(), new ParentDefault()))) {
            var builder = points(Parent.class, Child.class);
            order.forEach(builder::defaultImplementation);
            var context = builder.build();
            Resolution resolution = context.resolve("any");

            assertEquals("parent default", resolution.first(Parent.class).parent());
            assertEquals("child default", resolution.first(Child.class).child());
            for (var info : context.catalog().defaultImplementations()) {
                assertEquals(List.of(info.implementationClass() == ParentDefault.class ? Parent.class : Child.class),
                        info.extensionPoints());
            }
        }
    }

    @Test
    public void testChildDefaultAnswersForAParentWithoutOne() {
        var context = points(Parent.class, Child.class).defaultImplementation(new ChildDefault()).build();

        assertEquals("inherited", context.resolve("any").first(Parent.class).parent());
    }

    @Test
    public void testTwoInheritedDefaultsAreAmbiguousUnlessTheParentHasItsOwn() {
        var ambiguous = points(Parent.class, Child.class, OtherChild.class)
                .defaultImplementation(new ChildDefault()).defaultImplementation(new OtherChildDefault());

        assertRegistrationError(String.format("extension point [%s] has more than one default implementation: [%s] and [%s]",
                Parent.class.getName(), ChildDefault.class.getName(), OtherChildDefault.class.getName()), ambiguous::build);
        assertEquals("parent default",
                ambiguous.defaultImplementation(new ParentDefault()).build().resolve("any").first(Parent.class).parent());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testParamTypeComesFromTheMatcherOfADefinition() {
        var builder = points(Parent.class).defaultImplementation(new ParentDefault())
                .business((BusinessDefinition) BusinessDefinition.of("biz.int", new IntegerMatcher(), new ParentDefault()));
        assertEquals(Integer.class, builder.build().catalog().matcherParamType());

        builder.business((BusinessDefinition) BusinessDefinition.of("biz.string", new StringMatcher(), new ParentDefault()));
        assertRegistrationError("abilities and businesses match on different parameter types: [class java.lang.Integer, "
                + "class java.lang.String], they must share one (or set matcherParamType explicitly)", builder::build);
    }

    @Test
    public void testOnlyAProxyNeedsEveryClassOfTheSignatures() throws ReflectiveOperationException {
        ClassLoader loader = new WithoutPdf();
        Class<?> point = loader.loadClass(Report.class.getName());
        Object plain = loader.loadClass(PlainReport.class.getName()).getConstructor().newInstance();

        ExtensionContext<String> context = ExtensionContext.<String>builder().strict(false).extensionPoint(point).defaultImplementation(plain).build();

        assertSame(plain, context.resolve("any").first(point));
        NoClassDefFoundError e = assertThrows(NoClassDefFoundError.class, () -> context.proxy(point));
        assertEquals(Pdf.class.getName().replace('.', '/'), e.getMessage());
    }

    @Test
    public void testNullsAreRegistrationErrors() {
        Object impl = new ParentDefault();
        Matcher<Object> matcher = param -> true;

        assertRegistrationError("ability code should not be blank", () -> BusinessDefinition.of("biz", matcher, impl).ability(null));
        assertRegistrationError("ability code should not be blank", () -> MountInfo.ability(" "));
        assertRegistrationError("implementation should not be null", () -> BusinessDefinition.of("biz", matcher, null));
        assertRegistrationError("implementation should not be null", () -> AbilityDefinition.of("ability", matcher, null));
        assertRegistrationError("implementation should not be null", () -> DefaultImplementationDefinition.of(null));
        assertRegistrationError("implementation class should not be null",
                () -> BusinessDefinition.of("biz", matcher, impl).implementationClass(null));
        assertRegistrationError("points should not be empty or contain null",
                () -> DefaultImplementationDefinition.of(impl).forPoints());
        assertRegistrationError("implementation should not be null", () -> points().business((Object) null));
        assertRegistrationError("implementation should not be null", () -> points().ability(null, ParentDefault.class));
        assertRegistrationError("user class should not be null", () -> points().ability(impl, null));
        assertRegistrationError("definition should not be null", () -> points().business((BusinessDefinition<Object>) null));
        assertRegistrationError("points should not be empty or contain null",
                () -> DefaultImplementationDefinition.of(impl).forPoints((Class<?>[]) null));
        assertRegistrationError("extension points should not be null", () -> points((Class<?>[]) null));
        assertRegistrationError("ability codes should not be null",
                () -> AbilityDefinition.of("ability", matcher, impl).requires((String[]) null));
        assertRegistrationError("ability codes should not be null",
                () -> AbilityDefinition.of("ability", matcher, impl).excludes((String[]) null));
        assertRegistrationError("ability code should not be blank",
                () -> AbilityDefinition.of("ability", matcher, impl).requires("ability.other", null));
        assertRegistrationError("ability code should not be blank",
                () -> AbilityDefinition.of("ability", matcher, impl).excludes(" "));
        assertRegistrationError("point should not be null", () -> points().defaultImplementationFor(null, impl));
    }
}
