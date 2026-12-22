package com.skyroute.ignav;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.skyroute.ignav.domain.ApiKey;
import com.skyroute.ignav.domain.CallMode;
import com.skyroute.ignav.domain.IgnavTarget;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.net.URI;

/** Hexagonal dependency rules (BR1.5, AC1.2.1, docs/09-conventions.md) and the rules that protect the key. */
@AnalyzeClasses(packages = "com.skyroute.ignav", importOptions = ImportOption.DoNotIncludeTests.class)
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
    static final ArchRule onlyTheHttpAdapterUsesResilience4jAndTheHttpClient = noClasses()
            .that()
            .resideOutsideOfPackage("..adapters.out.http..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "io.github.resilience4j..",
                    "java.net.http..",
                    "org.springframework.web.client..",
                    "org.springframework.http.client..")
            .because("one class calls Ignav, with one time limit and one request for each call");

    @ArchTest
    static final ArchRule onlyTheCallModeCreatesTheTarget = noClasses()
            .that()
            .doNotBelongToAnyOf(CallMode.class)
            .should()
            .callConstructor(IgnavTarget.class, URI.class, ApiKey.class, boolean.class)
            .because("the address, the key and what an answer says about the call are decided together");

    @ArchTest
    static final ArchRule onlyTheCallModeCreatesTheKey = noClasses()
            .that()
            .doNotBelongToAnyOf(CallMode.class)
            .should()
            .callMethod(ApiKey.class, "of", String.class)
            .because("only the call mode knows whether there is a key");

    @ArchTest
    static final ArchRule onlyTheHttpAdapterReadsTheKey = noClasses()
            .that()
            .resideOutsideOfPackage("..adapters.out.http..")
            .should()
            .callMethod(ApiKey.class, "value")
            .because("the key goes into one header and nowhere else");
}
