package io.github.xiaoshicae.extension.core;

import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.core.catalog.ExtensionCatalog;
import io.github.xiaoshicae.extension.core.definition.DefaultImplementationDefinition;
import io.github.xiaoshicae.extension.core.exception.RegistrationException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static io.github.xiaoshicae.extension.core.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

public class DefaultImplementationTest {

    @ExtensionPoint
    public interface Greeting {
        String greet(String name);
    }

    @ExtensionPoint
    public interface Hook {
        void run(List<String> trail);

        default void runTwice(List<String> trail) {
            run(trail);
            run(trail);
        }
    }

    @Test
    public void testLambdaAsDefaultImplementation() {
        ExtensionContext<Param> context = ExtensionContext.<Param>builder().strict(false)
                .extensionPoint(Greeting.class)
                .defaultImplementationFor(Greeting.class, name -> "hello " + name)
                .build();

        assertEquals("hello bob", context.resolve(Param.of("x")).first(Greeting.class).greet("bob"));
        assertEquals(1, context.catalog().defaultImplementations().size());
        assertEquals(List.of(Greeting.class), context.catalog().defaultImplementations().get(0).extensionPoints());
    }

    @Test
    public void testLambdaDefaultCannotBeNull() {
        RegistrationException e = assertThrows(RegistrationException.class, () -> ExtensionContext.<Param>builder()
                .extensionPoint(Greeting.class).defaultImplementationFor(Greeting.class, null));
        assertEquals("implementation should not be null", e.getMessage());
    }

    @Test
    public void testLambdaDefaultStillConflictsWithAnotherDefault() {
        RegistrationException e = assertThrows(RegistrationException.class, () -> ExtensionContext.<Param>builder()
                .extensionPoint(Greeting.class)
                .defaultImplementationFor(Greeting.class, name -> "a")
                .defaultImplementationFor(Greeting.class, name -> "b")
                .build());
        assertTrue(e.getMessage().startsWith("extension point [" + Greeting.class.getName() + "] has more than one default implementation"));
    }

    @ExtensionPoint
    public interface Other {
        String other();
    }

    public static class Both implements Greeting, Other {
        public String greet(String name) {
            return "both-" + name;
        }

        public String other() {
            return "both-other";
        }
    }

    @Test
    public void testDefaultImplementationForOnlyCoversTheGivenPoint() {
        ExtensionContext<Param> context = ExtensionContext.<Param>builder().strict(false)
                .extensionPoint(Greeting.class, Other.class)
                .defaultImplementationFor(Greeting.class, new Both())
                .defaultImplementationFor(Other.class, () -> "separate-other")
                .build();

        var resolution = context.resolve(Param.of("x"));
        assertEquals("both-bob", resolution.first(Greeting.class).greet("bob"));
        assertEquals("separate-other", resolution.first(Other.class).other());
    }

    @Test
    public void testDefaultImplementationForRejectsAnUnregisteredPoint() {
        RegistrationException e = assertThrows(RegistrationException.class, () -> ExtensionContext.<Param>builder()
                .extensionPoint(Greeting.class)
                .defaultImplementationFor(Greeting.class, name -> "a")
                .defaultImplementationFor(Other.class, () -> "b")
                .build());
        assertTrue(e.getMessage().startsWith("extension point [" + Other.class.getName() + "] of default implementation ["), e.getMessage());
    }

    @Test
    public void testNoOpDefaultKeepsDefaultMethods() {
        ExtensionContext<Param> context = ExtensionContext.<Param>builder().strict(false).extensionPoint(Hook.class).build();

        List<String> trail = new ArrayList<>();
        Hook hook = context.resolve(Param.of("x")).first(Hook.class);
        hook.run(trail);
        hook.runTwice(trail);
        assertEquals(List.of(), trail);
        assertEquals(hook, hook);
        assertNotEquals(hook, new Object());
        assertEquals(hook.hashCode(), hook.hashCode());
    }

    interface HiddenSettings {
        default int timeout(int factor) {
            return 30 * factor;
        }
    }

    @ExtensionPoint
    public interface Configurable extends HiddenSettings {
        void configure(List<String> trail);

        default String name() {
            return "unnamed";
        }
    }

    @Test
    public void testDefaultMethodsOfANoOpDefaultReturnWhatTheyCompute() {
        ExtensionContext<Param> context = ExtensionContext.<Param>builder().strict(false).extensionPoint(Configurable.class).build();
        Configurable configurable = context.resolve(Param.of("x")).first(Configurable.class);

        assertEquals("unnamed", configurable.name());
        assertEquals(60, configurable.timeout(2), "inherited from a package-private interface");
    }

    @Test
    public void testNoOpDefaultIsNotListedAsAnExplicitDefaultImplementation() {
        ExtensionCatalog catalog = ExtensionContext.<Param>builder().extensionPoint(Hook.class).build().catalog();

        assertEquals(1, catalog.extensionPoints().size());
        assertEquals(List.of(), catalog.defaultImplementations());
    }

    public interface Answering {
        String answer();
    }

    @ExtensionPoint
    public interface InheritsAnAnswer extends Answering {
        void run();
    }

    @Test
    public void testExtensionPointWithAReturnValueStillNeedsAnExplicitDefault() {
        for (Class<?> point : List.of(Greeting.class, InheritsAnAnswer.class)) { // declared or inherited
            RegistrationException e = assertThrows(RegistrationException.class, () -> ExtensionContext.<Param>builder().extensionPoint(point).build());
            assertEquals("extension point [" + point.getName() + "] has no default implementation: add a @DefaultImplementation class for it "
                    + "(only an extension point whose methods all return void gets a no-op default automatically)", e.getMessage());
        }
    }

    @ExtensionPoint
    public interface PoliteGreeting extends Greeting {
    }

    @Test
    public void testADefaultMayBeGivenForAnExtensionPointAndItsParent() {
        PoliteGreeting both = name -> "dear " + name;
        ExtensionContextBuilder<Param> builder = ExtensionContext.<Param>builder().strict(false)
                .extensionPoint(Greeting.class, PoliteGreeting.class)
                .defaultImplementation(DefaultImplementationDefinition.of(both).forPoints(Greeting.class, PoliteGreeting.class));

        assertSame(both, builder.build().resolve(Param.of("x")).first(Greeting.class));
        // claimed by name: another default for the parent is a conflict here, not the one that takes precedence
        RegistrationException e = assertThrows(RegistrationException.class,
                () -> builder.defaultImplementationFor(Greeting.class, name -> "hello " + name).build());
        assertTrue(e.getMessage().startsWith("extension point [" + Greeting.class.getName() + "] has more than one default implementation: ["), e.getMessage());
    }
}
