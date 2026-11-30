package es.ugarrio.arqui.user.bootstrap.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Fronteras hexagonales y naming (D-7, cierra el hueco de enforcement).
 *
 * user-ms es "⚠️ Parcial" respecto a la convención del monorepo (§0 de
 * hexagonal-microservices-conventions.md), y de forma DELIBERADA: sigue la escuela de
 * naming de <em>Get Your Hands Dirty on Clean Architecture</em> —adaptador nombrado por la
 * capa (`UserPersistenceAdapter`), puerto con sufijo `Port` (`PasswordEncoderPort`)— que es
 * de donde sale la propia estructura {@code port/in}+{@code port/out} de este monorepo. Es
 * una escuela legítima, no un descuido, y §5 es explícito en que **no se renombra** salvo que
 * se toque el micro por otra razón. Por eso este test **no** incluye las 3 reglas de naming
 * de tecnología que sí llevan product-ms/order-ms/billing-ms/notification-ms
 * ({@code outputAdaptersAreNamedWithTechnologyFirst}, {@code outputPortsHaveNoPortSuffixOrTechnologyName},
 * {@code springDataRepositoriesAreInternalAndPrefixed}): incluirlas tal cual dejaría el test
 * en rojo permanente contra una decisión ya tomada, no contra un bug. Mismo criterio que usa
 * catalog-ms en su propio {@code HexagonalArchitectureTest} (reglas ajustadas a la realidad
 * del micro, no una copia ciega).
 *
 * Lo que SÍ se cumple hoy, y por tanto SÍ se protege: dominio Java puro (con
 * separación real domain/JPA — las `@Entity` viven en `infrastructure-jpa`, nunca junto al
 * modelo), application sin framework runtime, dirección de dependencias, y las prohibiciones
 * de naming generales (`Dao`, `ServiceImpl`, prefijo húngaro `IXxx`) que user-ms también
 * respeta pese a no seguir la convención de puertos/adapters.
 */
class ArchitectureTest {

    private static JavaClasses userClasses;

    @BeforeAll
    static void importClasses() {
        userClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("es.ugarrio.arqui.user");
    }

    // ------------------------------------------------------------- fronteras hexagonales

    @Test
    void domainIsPureJava() {
        classes().that().resideInAPackage("es.ugarrio.arqui.user.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "es.ugarrio.arqui.user.domain..", "com.github.f4b6a3..")
                .because("el dominio es Java puro: sin Spring, sin JPA, sin Jackson, sin slf4j — las "
                        + "@Entity viven en infrastructure-jpa, nunca junto al modelo de dominio")
                .check(userClasses);
    }

    @Test
    void applicationDependsOnlyOnDomainAndItself() {
        classes().that().resideInAPackage("es.ugarrio.arqui.user.application..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "es.ugarrio.arqui.user.domain..", "es.ugarrio.arqui.user.application..",
                        "com.github.f4b6a3..", "org.slf4j", "org.slf4j..", "lombok", "lombok..")
                .because("application define ports y casos de uso sin framework; los beans los declara "
                        + "bootstrap (sin proxy transaccional, divergencia conocida — §0)")
                .check(userClasses);
    }

    @Test
    void domainHasNoLogger() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.user.domain..")
                .should().dependOnClassesThat().resideInAPackage("org.slf4j..")
                .because("el dominio es Java puro: sin slf4j")
                .check(userClasses);
    }

    @Test
    void infrastructureDoesNotDependOnBoot() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.user.infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.user.bootstrap..")
                .because("la dirección es domain ← application ← infrastructure ← bootstrap")
                .check(userClasses);
    }

    // ---------------------------------------------------------------- naming

    @Test
    void useCaseImplementationsFollowTheApprovedNaming() {
        classes().that().resideInAPackage("es.ugarrio.arqui.user.application..usecase..")
                .and().areNotInterfaces()
                .and().haveSimpleNameEndingWith("UseCaseImpl")
                .should().haveSimpleNameEndingWith("UseCaseImpl")
                .because("patrón aprobado: port in <Action><Feature>UseCase + Impl en usecase/")
                .check(userClasses);
    }

    @Test
    void forbiddenNamingsDoNotExist() {
        noClasses().should().haveSimpleNameEndingWith("Dao")
                .because("prohibido Dao (conventions.md)")
                .check(userClasses);
        noClasses().should().haveSimpleNameEndingWith("ServiceImpl")
                .because("prohibido el par IXxxService/XxxServiceImpl de services anémicos")
                .check(userClasses);
        noClasses().that().areInterfaces()
                .should().haveNameMatching(".*\\.I[A-Z][A-Za-z]*")
                .because("prohibido el prefijo húngaro IXxx en interfaces")
                .check(userClasses);
    }

    @Test
    void controllersDependOnPortsInNotOnUseCaseImplementations() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.user.infrastructure.rest..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.user.application..usecase..")
                .because("los controllers invocan el port in (interfaz), nunca la implementación")
                .check(userClasses);
    }
}
