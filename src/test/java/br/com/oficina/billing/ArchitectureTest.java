package br.com.oficina.billing;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Fronteiras da arquitetura hexagonal: as dependências apontam para o domínio. */
@AnalyzeClasses(packages = "br.com.oficina.billing", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule DOMAIN_IS_FRAMEWORK_FREE = noClasses().that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage("jakarta..", "io.quarkus..", "org.hibernate..",
            "software.amazon..", "com.fasterxml..", "..application..", "..infrastructure..", "..interfaces..");

    @ArchTest
    static final ArchRule APPLICATION_IGNORES_ADAPTERS = noClasses().that().resideInAPackage("..application..")
        .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "..interfaces..");
}
