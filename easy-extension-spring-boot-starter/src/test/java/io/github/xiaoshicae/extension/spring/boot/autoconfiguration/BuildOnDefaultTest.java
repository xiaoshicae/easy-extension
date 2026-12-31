package io.github.xiaoshicae.extension.spring.boot.autoconfiguration;

import io.github.xiaoshicae.extension.core.ExtensionContext;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.EasyExtensionAutoConfiguration;
import io.github.xiaoshicae.extension.spring.boot.buildonfixture.BuildOnConfig;
import io.github.xiaoshicae.extension.spring.boot.buildonfixture.BuildOnConfig.Endless;
import io.github.xiaoshicae.extension.spring.boot.buildonfixture.BuildOnConfig.Freight;
import io.github.xiaoshicae.extension.spring.boot.buildonfixture.BuildOnConfig.Tax;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An implementation that builds on the default one injects it by its class, or by bean name if it is a lambda.
 */
@SuppressWarnings("unchecked")
public class BuildOnDefaultTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyExtensionAutoConfiguration.class))
            .withUserConfiguration(BuildOnConfig.class);

    @Test
    public void testTheDefaultImplementationIsInjectedByClassOrBeanName() {
        runner.run(spring -> {
            ExtensionContext<String> context = spring.getBean(ExtensionContext.class);
            context.runWith("biz.surcharge", () -> {
                assertEquals(11, spring.getBean(Freight.class).freight());
                assertEquals(7, spring.getBean(Tax.class).tax());
            });
        });
    }

    @Test
    public void testInjectingTheOwnExtensionPointIsExplained() {
        runner.run(spring -> {
            ExtensionContext<String> context = spring.getBean(ExtensionContext.class);
            context.runWith("biz.endless", () -> {
                StackOverflowError e = assertThrows(StackOverflowError.class, () -> spring.getBean(Freight.class).freight());
                assertTrue(e.getMessage().startsWith("nested calls of extension points, among them freight() of [" + Freight.class.getName()
                        + "] answered by [" + Endless.class.getName() + "]"), e.getMessage());
            });
        });
    }
}
