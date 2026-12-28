package com.skyroute.search;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.skyroute.search.application.AskSite;
import com.skyroute.search.application.GetOffer;
import com.skyroute.search.application.ProviderSearchPort;
import com.skyroute.search.application.RequestBookingLink;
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
    static final ArchRule onlyTheClientAndTheCircuitUseResilience4j = noClasses()
            .that()
            .resideOutsideOfPackages("..adapters.out.http..", "..adapters.out.circuit..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("io.github.resilience4j..")
            .because("the use cases see a time limit and a circuit, not a library");

    @ArchTest
    static final ArchRule onlyTheThreeUseCasesWithAPermissionCallAProvider = noClasses()
            .that()
            .resideOutsideOfPackage("..adapters.out.http..")
            .and()
            .doNotHaveFullyQualifiedName(AskSite.class.getName())
            .and()
            .doNotHaveFullyQualifiedName(GetOffer.class.getName())
            .and()
            .doNotHaveFullyQualifiedName(RequestBookingLink.class.getName())
            .should()
            .callMethodWhere(target(owner(assignableTo(ProviderSearchPort.class)))
                    .or(target(owner(assignableTo(ProviderSearchPort.CallPlace.class)))))
            .because("every call that can spend an allowance is reserved first (BR5.2, NFR17.1)");

    @ArchTest
    static final ArchRule onlyTheProviderAdapterCallsOverHttp = noClasses()
            .that()
            .resideOutsideOfPackages("..adapters.out.http..", "..config..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework.web.client..", "org.springframework.http.client..", "java.net.http..")
            .because("no other code knows the address of the provider adapter");
}
