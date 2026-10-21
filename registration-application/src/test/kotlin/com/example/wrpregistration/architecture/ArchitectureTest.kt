package com.example.wrpregistration.architecture

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(
    packages = ["com.example.wrpregistration"],
    importOptions = [ImportOption.DoNotIncludeTests::class],
)
class LayeredArchitectureTest {

    companion object {

        @ArchTest
        @JvmField
        val domainMustNotDependOnOuterLayers: ArchRule =
            noClasses()
                .that()
                .resideInAPackage("..domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                    "..application..",
                    "..presentation..",
                    "..infrastructure..",
                    "..configuration..",
                    "org.springframework..",
                    "tools.jackson..",
                    "com.fasterxml.jackson..",
                    "java.sql..",
                    "jakarta.persistence..",
                )
                .because(
                    "the domain must contain pure business logic " +
                            "and must not depend on frameworks or outer layers",
                )

        @ArchTest
        @JvmField
        val applicationMustNotDependOnOuterLayers: ArchRule =
            noClasses()
                .that()
                .resideInAPackage("..application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                    "..presentation..",
                    "..infrastructure..",
                    "..configuration..",
                )
                .because(
                    "the application layer must not depend on outer layers",
                )

        @ArchTest
        @JvmField
        val topLevelPackagesMustBeFreeOfCycles: ArchRule =
            slices()
                .matching("com.example.wrpregistration.(*)..")
                .should()
                .beFreeOfCycles()
                .because("dependencies between architectural layers must be acyclic")
    }
}
