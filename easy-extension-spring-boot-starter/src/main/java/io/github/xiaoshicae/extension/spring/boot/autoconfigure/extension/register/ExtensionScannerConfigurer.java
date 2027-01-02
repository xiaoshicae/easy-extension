package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register;

import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.scanner.ExtensionComponentScanner;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotContribution;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotProcessor;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Scans the registered packages. There is exactly one of these per context; {@link #registerScanPackages} adds packages to it
 * from wherever they come (auto-configuration packages, {@code @ExtensionScan}).
 */
public class ExtensionScannerConfigurer
        implements BeanDefinitionRegistryPostProcessor, BeanFactoryInitializationAotProcessor, ApplicationContextAware, Ordered {
    static final String BEAN_NAME = ExtensionScannerConfigurer.class.getName();

    private String scanPackages;
    private ApplicationContext applicationContext;

    public String getScanPackages() {
        return scanPackages;
    }

    public void setScanPackages(String scanPackages) {
        this.scanPackages = scanPackages;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    /**
     * Before the {@code RefreshScope} of Spring Cloud ({@code LOWEST_PRECEDENCE - 100}): it replaces the scoped proxies
     * registered so far by ones that make a refresh wait for the calls that are running. Apart from that, as late as possible.
     */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 200;
    }

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
        ExtensionComponentScanner scanner = new ExtensionComponentScanner(registry);
        // otherwise @Profile and @Conditional... on scanned classes see system properties only, not the application's configuration
        scanner.setEnvironment(applicationContext.getEnvironment());
        scanner.setResourceLoader(applicationContext);
        // placeholders first: the value of one may be a list
        String packages = applicationContext.getEnvironment().resolvePlaceholders(scanPackages);
        scanner.scan(StringUtils.tokenizeToStringArray(packages, ConfigurableApplicationContext.CONFIG_LOCATION_DELIMITERS));
    }

    /**
     * Nothing to generate: what the scan found is among the generated bean definitions already. Implementing this keeps the
     * scan itself out of them. It would run again when the application starts, and every configuration class with it.
     */
    @Override
    public BeanFactoryInitializationAotContribution processAheadOfTime(ConfigurableListableBeanFactory beanFactory) {
        return null;
    }

    /**
     * Adds packages to the scan; a package already covered by a parent package is dropped.
     */
    static void registerScanPackages(BeanDefinitionRegistry registry, Collection<String> packages) {
        Set<String> merged = new LinkedHashSet<>();
        if (registry.containsBeanDefinition(BEAN_NAME)) {
            Object existing = registry.getBeanDefinition(BEAN_NAME).getPropertyValues().get("scanPackages");
            if (existing != null) {
                merged.addAll(Arrays.asList(StringUtils.commaDelimitedListToStringArray(existing.toString())));
            }
        }
        packages.stream().filter(StringUtils::hasText).forEach(merged::add);
        if (merged.isEmpty()) {
            return;
        }

        BeanDefinitionBuilder builder = BeanDefinitionBuilder.genericBeanDefinition(ExtensionScannerConfigurer.class)
                .addPropertyValue("scanPackages", StringUtils.collectionToCommaDelimitedString(withoutNestedPackages(merged)))
                .setRole(BeanDefinition.ROLE_INFRASTRUCTURE);
        if (registry.containsBeanDefinition(BEAN_NAME)) {
            registry.removeBeanDefinition(BEAN_NAME);
        }
        registry.registerBeanDefinition(BEAN_NAME, builder.getBeanDefinition());
    }

    private static List<String> withoutNestedPackages(Set<String> packages) {
        List<String> result = new ArrayList<>();
        for (String candidate : packages) {
            boolean covered = packages.stream().anyMatch(other -> !other.equals(candidate) && candidate.startsWith(other + "."));
            if (!covered) {
                result.add(candidate);
            }
        }
        return result;
    }
}
