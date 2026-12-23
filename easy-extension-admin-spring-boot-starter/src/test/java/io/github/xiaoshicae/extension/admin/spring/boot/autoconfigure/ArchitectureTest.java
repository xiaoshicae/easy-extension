package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * The admin module builds on the public API of core only, and does not need the starter.
 */
@AnalyzeClasses(packages = "io.github.xiaoshicae.extension.admin", importOptions = ImportOption.DoNotIncludeTests.class)
public class ArchitectureTest {

    @ArchTest
    static final ArchRule adminUsesNeitherCoreInternalsNorTheStarter = noClasses().should().dependOnClassesThat()
            .resideInAnyPackage("io.github.xiaoshicae.extension.core.internal..", "io.github.xiaoshicae.extension.spring..");
}
