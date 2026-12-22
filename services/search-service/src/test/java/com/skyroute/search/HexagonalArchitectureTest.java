package com.skyroute.search;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Hexagonal dependency rules (BR1.5, AC1.2.1, docs/09-conventions.md). */
@AnalyzeClasses(packages = "com.skyroute.search", importOptions = ImportOption.DoNotIncludeTests.class)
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
            .because("use cases talk to the outside only through ports");

    @ArchTest
    static final ArchRule onlyTheRedisAdapterUsesSpringDataRedis = noClasses()
            .that()
            .resideOutsideOfPackages("..adapters.out.redis..", "..config..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.data..", "io.lettuce..")
            .because("the rest of the service knows only its ports; config wires the connection");

    @ArchTest
    static final ArchRule configOnlyPassesTheRedisConnectionOn = noClasses()
            .that()
            .resideInAPackage("..config..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.data.redis.core..", "io.lettuce..");

    @ArchTest
    static final ArchRule onlyTheProviderAdapterUsesResilience4j = noClasses()
            .that()
            .resideOutsideOfPackage("..adapters.out.http..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("io.github.resilience4j..")
            .because("the time limit, and in phase 2 the retry and the circuit breaker, are in one place");
}
