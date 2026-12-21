package com.skyroute.gateway;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Hexagonal dependency rules (BR1.5, AC1.2.1, docs/09-conventions.md). */
@AnalyzeClasses(packages = "com.skyroute.gateway", importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    @ArchTest
    static final ArchRule domainDependsOnlyOnJavaAndItself = classes()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "..domain..")
            .because("the domain has no Spring, no library and no adapter dependency");

    @ArchTest
    static final ArchRule applicationDoesNotDependOnAdaptersOrSpring = noClasses()
            .that()
            .resideInAPackage("..application..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("..adapters..", "org.springframework..")
            .allowEmptyShould(true)
            .because("use cases talk to the outside only through ports");
}
