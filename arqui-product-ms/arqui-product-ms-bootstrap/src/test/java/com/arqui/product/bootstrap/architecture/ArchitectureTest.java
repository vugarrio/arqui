package com.arqui.product.bootstrap.architecture;

import com.arqui.product.application.port.out.messaging.ProductEventPublisher;
import com.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Fronteras hexagonales y naming (design.md §8). El compilador ya es la policía de la
 * dirección de dependencias entre módulos; ArchUnit vigila lo que el compilador no ve:
 * frameworks colándose en domain/application y el naming de ports/adapters.
 * Se ejecuta desde bootstrap porque es el único módulo que ve todos los demás.
 */
class ArchitectureTest {

    private static JavaClasses productClasses;

    @BeforeAll
    static void importClasses() {
        productClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.arqui.product");
    }

    // ------------------------------------------------------------- fronteras

    @Test
    void domainIsPureJava() {
        classes().that().resideInAPackage("com.arqui.product.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "com.arqui.product.domain..", "com.github.f4b6a3..")
                .because("el dominio es Java puro: sin Spring, sin JPA, sin Jackson, sin slf4j (arch21)")
                .check(productClasses);
    }

    @Test
    void applicationDependsOnlyOnDomainAndItself() {
        classes().that().resideInAPackage("com.arqui.product.application..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "com.arqui.product.domain..", "com.arqui.product.application..",
                        "org.slf4j", "org.slf4j..", "lombok", "lombok..")
                .because("application define ports y casos de uso sin framework; los beans los declara bootstrap. "
                        + "Se permite org.slf4j (via @Slf4j de Lombok) solo para loggers INFO en use cases "
                        + "(conventions.md §Logging); lombok es procesador de anotaciones en compile-time, "
                        + "no framework en runtime")
                .check(productClasses);
    }

    @Test
    void domainHasNoLogger() {
        noClasses().that().resideInAPackage("com.arqui.product.domain..")
                .should().dependOnClassesThat().resideInAPackage("org.slf4j..")
                .because("el dominio es Java puro: sin slf4j (conventions.md §Logging, arch21)")
                .check(productClasses);
    }

    @Test
    void infrastructureDoesNotDependOnBoot() {
        noClasses().that().resideInAPackage("com.arqui.product.infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("com.arqui.product.bootstrap..")
                .because("la dirección es domain ← application ← infrastructure ← bootstrap")
                .check(productClasses);
    }

    // ---------------------------------------------------------------- naming

    @Test
    void persistenceAdaptersAreNamedWithTechnologyFirst() {
        classes().that().implement(ProductRepository.class)
                .or().implement(MasterdataReplicaRepository.class)
                .and().resideInAPackage("com.arqui.product.infrastructure..")
                .should().haveSimpleNameStartingWith("Jdbc")
                .because("adapter de persistencia = Jdbc<Feature>Repository (conventions.md)")
                .check(productClasses);
    }

    @Test
    void eventPublisherAdapterIsTheOutboxOne() {
        classes().that().implement(ProductEventPublisher.class)
                .should().haveSimpleNameStartingWith("Outbox")
                .because("la publicación de eventos va SIEMPRE vía outbox (design-drivers)")
                .check(productClasses);
    }

    @Test
    void useCaseImplementationsFollowTheApprovedNaming() {
        classes().that().resideInAPackage("com.arqui.product.application..usecase..")
                .should().haveSimpleNameEndingWith("UseCaseImpl")
                .because("patrón aprobado del monorepo: port in <Action><Feature>UseCase + Impl en usecase/")
                .check(productClasses);
    }

    @Test
    void forbiddenNamingsDoNotExist() {
        noClasses().should().haveSimpleNameEndingWith("Dao")
                .because("prohibido Dao (conventions.md)")
                .check(productClasses);
        noClasses().should().haveSimpleNameEndingWith("ServiceImpl")
                .because("prohibido el par IXxxService/XxxServiceImpl de services anémicos")
                .check(productClasses);
        noClasses().that().areInterfaces()
                .should().haveNameMatching(".*\\.I[A-Z][A-Za-z]*")
                .because("prohibido el prefijo húngaro IXxx en interfaces")
                .check(productClasses);
    }

    @Test
    void springDataRepositoriesAreInternalAndPrefixed() {
        classes().that().areInterfaces()
                .and().resideInAPackage("com.arqui.product.infrastructure.persistence.repository..")
                .should().haveSimpleNameStartingWith("SpringData")
                .because("el repo interno no es el port: SpringData<Feature>Repository")
                .check(productClasses);
    }

    @Test
    void controllersDependOnPortsInNotOnUseCaseImplementations() {
        noClasses().that().resideInAPackage("com.arqui.product.infrastructure.rest..")
                .should().dependOnClassesThat().resideInAPackage("com.arqui.product.application.product.usecase..")
                .because("los controllers invocan el port in (interfaz), nunca la implementación")
                .check(productClasses);
    }
}
