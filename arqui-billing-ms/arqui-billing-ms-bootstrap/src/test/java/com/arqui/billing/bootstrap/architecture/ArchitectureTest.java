package com.arqui.billing.bootstrap.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Fronteras hexagonales y naming (enforcement estándar del monorepo). El compilador ya
 * vigila la dirección de dependencias entre módulos Maven; ArchUnit vigila lo que el
 * compilador NO ve: frameworks colándose en domain/application, naming de ports/adapters
 * y que los adapters no se crucen entre sí. Se ejecuta desde bootstrap porque es el único
 * módulo que ve todos los demás.
 */
class ArchitectureTest {

    private static JavaClasses billingClasses;

    @BeforeAll
    static void importClasses() {
        billingClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.arqui.billing");
    }

    // ------------------------------------------------------------- fronteras

    @Test
    void domainIsPureJava() {
        classes().that().resideInAPackage("com.arqui.billing.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "com.arqui.billing.domain..", "com.github.f4b6a3..")
                .because("el dominio es Java puro: sin Spring, sin Jackson, sin slf4j (arch21)")
                .check(billingClasses);
    }

    @Test
    void applicationDependsOnlyOnDomainAndItself() {
        classes().that().resideInAPackage("com.arqui.billing.application..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "com.arqui.billing.domain..", "com.arqui.billing.application..",
                        "org.slf4j", "org.slf4j..", "lombok", "lombok..")
                .because("application define ports y casos de uso sin framework; los beans los declara bootstrap. "
                        + "Se permite org.slf4j (via @Slf4j de Lombok) solo para hitos INFO en use cases "
                        + "(conventions.md §Logging); lombok es procesador de anotaciones en compile-time, "
                        + "no framework en runtime")
                .check(billingClasses);
    }

    @Test
    void domainHasNoLogger() {
        noClasses().that().resideInAPackage("com.arqui.billing.domain..")
                .should().dependOnClassesThat().resideInAnyPackage("org.slf4j", "org.slf4j..")
                .because("el dominio es Java puro: sin slf4j (conventions.md §Logging, arch21)")
                .check(billingClasses);
    }

    @Test
    void infrastructureDoesNotDependOnBoot() {
        noClasses().that().resideInAPackage("com.arqui.billing.infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("com.arqui.billing.bootstrap..")
                .because("la dirección es domain ← application ← infrastructure ← bootstrap")
                .check(billingClasses);
    }

    @Test
    void adaptersDoNotDependOnEachOther() {
        String[] adapters = {"persistence", "messaging", "rest", "pdf"};
        for (String adapter : adapters) {
            for (String other : adapters) {
                if (!adapter.equals(other)) {
                    noClasses().that().resideInAPackage("com.arqui.billing.infrastructure." + adapter + "..")
                            .should().dependOnClassesThat()
                            .resideInAPackage("com.arqui.billing.infrastructure." + other + "..")
                            .because("los adapters solo se hablan a través de ports de application")
                            .check(billingClasses);
                }
            }
        }
    }

    // ---------------------------------------------------------------- naming

    @Test
    void persistenceAdaptersAreNamedWithTechnologyFirst() {
        classes().that().resideInAPackage("com.arqui.billing.infrastructure.persistence.adapter..")
                .should().haveSimpleNameStartingWith("Jdbc")
                .because("adapter de persistencia = Jdbc<Feature><Port> (conventions.md)")
                .check(billingClasses);
    }

    @Test
    void useCaseImplementationsFollowTheApprovedNaming() {
        classes().that().resideInAPackage("com.arqui.billing.application..usecase..")
                .should().haveSimpleNameEndingWith("UseCaseImpl")
                .because("patrón aprobado del monorepo: port in <Action><Feature>UseCase + Impl en usecase/")
                .check(billingClasses);
    }

    @Test
    void forbiddenNamingsDoNotExist() {
        noClasses().should().haveSimpleNameEndingWith("Dao")
                .because("prohibido Dao (conventions.md)")
                .check(billingClasses);
        noClasses().should().haveSimpleNameEndingWith("ServiceImpl")
                .because("prohibido el par IXxxService/XxxServiceImpl de services anémicos")
                .check(billingClasses);
        noClasses().that().areInterfaces()
                .should().haveNameMatching(".*\\.I[A-Z][A-Za-z]*")
                .because("prohibido el prefijo húngaro IXxx en interfaces")
                .check(billingClasses);
    }

    @Test
    void springDataRepositoriesAreInternalAndPrefixed() {
        classes().that().areInterfaces()
                .and().resideInAPackage("com.arqui.billing.infrastructure.persistence.repository..")
                .should().haveSimpleNameStartingWith("SpringData")
                .because("el repo interno no es el port: SpringData<Feature>Repository")
                .check(billingClasses);
    }

    @Test
    void controllersDependOnPortsInNotOnUseCaseImplementations() {
        noClasses().that().resideInAPackage("com.arqui.billing.infrastructure.rest..")
                .should().dependOnClassesThat().resideInAPackage("com.arqui.billing.application..usecase..")
                .because("los controllers invocan el port in (interfaz), nunca la implementación")
                .check(billingClasses);
    }
}
