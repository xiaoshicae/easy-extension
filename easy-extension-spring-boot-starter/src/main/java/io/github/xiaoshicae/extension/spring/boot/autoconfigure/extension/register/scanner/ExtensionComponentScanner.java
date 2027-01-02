package io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.scanner;

import io.github.xiaoshicae.extension.core.annotation.Ability;
import io.github.xiaoshicae.extension.core.annotation.Business;
import io.github.xiaoshicae.extension.core.annotation.DefaultImplementation;
import io.github.xiaoshicae.extension.core.annotation.ExtensionPoint;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.factorybean.AllMatchedExtensionFactoryBean;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.factorybean.FirstMatchedExtensionFactoryBean;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ExtensionPointBeanNameGenerator;
import io.github.xiaoshicae.extension.spring.boot.autoconfigure.extension.register.beannamegenerator.ProviderBeanNameGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;
import org.springframework.core.ResolvableType;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.MethodMetadata;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;

import java.util.List;

/**
 * Scans the packages once for everything the framework needs from the classpath:
 * <ul>
 *   <li>{@code @ExtensionPoint} interfaces: registered as an {@link ExtensionPointHolder} plus the two injectable
 *   proxies (first matched, all matched);</li>
 *   <li>{@code @Ability}, {@code @Business} and {@code @DefaultImplementation} classes: registered as ordinary beans,
 *   so they can use dependency injection like any other component.</li>
 * </ul>
 */
public class ExtensionComponentScanner extends ClassPathBeanDefinitionScanner {
    private static final Logger log = LoggerFactory.getLogger(ExtensionComponentScanner.class); // the inherited logger is not SLF4J

    public ExtensionComponentScanner(BeanDefinitionRegistry registry) {
        super(registry, false);
        setBeanNameGenerator(new ProviderBeanNameGenerator());
        addIncludeFilter(new AnnotationTypeFilter(ExtensionPoint.class));
        addIncludeFilter(new AnnotationTypeFilter(Ability.class));
        addIncludeFilter(new AnnotationTypeFilter(Business.class));
        addIncludeFilter(new AnnotationTypeFilter(DefaultImplementation.class));
    }

    @Override
    protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
        AnnotationMetadata metadata = beanDefinition.getMetadata();
        if (metadata.isInterface()) {
            // extension points are interfaces, which the default check rejects
            return metadata.isIndependent() && metadata.isAnnotated(ExtensionPoint.class.getName());
        }
        // everything else must be a concrete class carrying one of the provider annotations
        // (an @ExtensionPoint on a class is not an extension point)
        return super.isCandidateComponent(beanDefinition) && isProvider(metadata);
    }

    /**
     * A bean of the application takes the place of a scanned class of the same name, if overriding is allowed. That is how to
     * replace a provider, but the name may also be the only thing they have in common. An extension point is not registered
     * under the name it has here, so a bean of that name, e.g. its default implementation, is not in its way.
     */
    @Override
    protected boolean checkCandidate(String beanName, BeanDefinition definition) {
        if (isInterface(definition)) {
            return true;
        }
        boolean register = super.checkCandidate(beanName, definition);
        if (!register) {
            String existing = typeName(getRegistry().getBeanDefinition(beanName));
            if (!definition.getBeanClassName().equals(existing)) {
                log.warn("[Easy Extension] [{}] is not registered: the application has a bean named [{}] already, a [{}], and that "
                        + "takes its place. Rename one of them if this is not intended", definition.getBeanClassName(), beanName, existing);
            }
        }
        return register;
    }

    private static String typeName(BeanDefinition definition) {
        if (definition.getOriginatingBeanDefinition() != null) {
            return typeName(definition.getOriginatingBeanDefinition()); // of a scoped bean, whose name belongs to its proxy
        }
        MethodMetadata beanMethod = definition instanceof AnnotatedBeanDefinition annotated ? annotated.getFactoryMethodMetadata() : null;
        return beanMethod != null ? beanMethod.getReturnTypeName() : definition.getBeanClassName();
    }

    @Override
    protected void registerBeanDefinition(BeanDefinitionHolder holder, BeanDefinitionRegistry registry) {
        // for a scoped bean (@RefreshScope, ...) this is the definition of the proxy, which has no metadata
        if (isInterface(holder.getBeanDefinition())) {
            registerExtensionPoint(holder.getBeanDefinition().getBeanClassName(), registry);
        } else {
            super.registerBeanDefinition(holder, registry);
        }
    }

    private static boolean isInterface(BeanDefinition definition) {
        return definition instanceof AnnotatedBeanDefinition annotated && annotated.getMetadata().isInterface();
    }

    private static boolean isProvider(AnnotationMetadata metadata) {
        return metadata.isAnnotated(Ability.class.getName())
                || metadata.isAnnotated(Business.class.getName())
                || metadata.isAnnotated(DefaultImplementation.class.getName());
    }

    private void registerExtensionPoint(String extensionPointClassName, BeanDefinitionRegistry registry) {
        ClassLoader classLoader = getResourceLoader() != null ? getResourceLoader().getClassLoader() : null;
        Class<?> extensionPointClass = ClassUtils.resolveClassName(extensionPointClassName, classLoader);

        // first matched: primary, so that plain by-type injection of the extension point also gets the proxy
        RootBeanDefinition firstDefinition = new RootBeanDefinition(FirstMatchedExtensionFactoryBean.class);
        firstDefinition.getConstructorArgumentValues().addIndexedArgumentValue(0, extensionPointClassName);
        firstDefinition.setAttribute(FactoryBean.OBJECT_TYPE_ATTRIBUTE, extensionPointClass);
        // the same for AOT processing, which drops the attribute: without the type, whoever looks for beans of some type creates
        // the proxies, and the context with them, possibly before its configuration properties can be bound
        firstDefinition.setTargetType(ResolvableType.forClassWithGenerics(FirstMatchedExtensionFactoryBean.class, extensionPointClass));
        firstDefinition.setPrimary(true);
        registerIfAbsent(registry, ExtensionPointBeanNameGenerator.genFirstMatchedExtensionBeanName(extensionPointClassName), firstDefinition);

        BeanDefinitionBuilder all = BeanDefinitionBuilder.genericBeanDefinition(AllMatchedExtensionFactoryBean.class);
        all.addConstructorArgValue(extensionPointClassName);
        AbstractBeanDefinition allDefinition = all.getBeanDefinition();
        allDefinition.setAttribute(FactoryBean.OBJECT_TYPE_ATTRIBUTE, ResolvableType.forClassWithGenerics(List.class, extensionPointClass));
        registerIfAbsent(registry, ExtensionPointBeanNameGenerator.genAllMatchedExtensionBeanName(extensionPointClassName), allDefinition);

        BeanDefinitionBuilder holder = BeanDefinitionBuilder.genericBeanDefinition(ExtensionPointHolder.class);
        holder.addConstructorArgValue(extensionPointClassName);
        registerIfAbsent(registry, ExtensionPointBeanNameGenerator.genExtensionClassHolderBeanName(extensionPointClassName), holder.getBeanDefinition());
    }

    // overlapping scan packages must not register the same extension point twice
    private static void registerIfAbsent(BeanDefinitionRegistry registry, String beanName, AbstractBeanDefinition definition) {
        if (!registry.containsBeanDefinition(beanName)) {
            registry.registerBeanDefinition(beanName, definition);
        }
    }
}
