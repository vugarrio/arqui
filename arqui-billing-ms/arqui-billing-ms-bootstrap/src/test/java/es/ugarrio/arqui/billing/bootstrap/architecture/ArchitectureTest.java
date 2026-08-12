package es.ugarrio.arqui.billing.bootstrap.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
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
                .importPackages("es.ugarrio.arqui.billing");
    }

    // ------------------------------------------------------------- fronteras

    @Test
    void domainIsPureJava() {
        classes().that().resideInAPackage("es.ugarrio.arqui.billing.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "es.ugarrio.arqui.billing.domain..", "com.github.f4b6a3..")
                .because("el dominio es Java puro: sin Spring, sin Jackson, sin slf4j (arch21)")
                .check(billingClasses);
    }

    @Test
    void applicationDependsOnlyOnDomainAndItself() {
        classes().that().resideInAPackage("es.ugarrio.arqui.billing.application..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "es.ugarrio.arqui.billing.domain..", "es.ugarrio.arqui.billing.application..",
                        "org.slf4j", "org.slf4j..", "lombok", "lombok..")
                .because("application define ports y casos de uso sin framework; los beans los declara bootstrap. "
                        + "Se permite org.slf4j (via @Slf4j de Lombok) solo para hitos INFO en use cases "
                        + "(conventions.md §Logging); lombok es procesador de anotaciones en compile-time, "
                        + "no framework en runtime")
                .check(billingClasses);
    }

    @Test
    void domainHasNoLogger() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.billing.domain..")
                .should().dependOnClassesThat().resideInAnyPackage("org.slf4j", "org.slf4j..")
                .because("el dominio es Java puro: sin slf4j (conventions.md §Logging, arch21)")
                .check(billingClasses);
    }

    @Test
    void infrastructureDoesNotDependOnBoot() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.billing.infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.billing.bootstrap..")
                .because("la dirección es domain ← application ← infrastructure ← bootstrap")
                .check(billingClasses);
    }

    @Test
    void adaptersDoNotDependOnEachOther() {
        String[] adapters = {"persistence", "messaging", "rest", "pdf"};
        for (String adapter : adapters) {
            for (String other : adapters) {
                if (!adapter.equals(other)) {
                    noClasses().that().resideInAPackage("es.ugarrio.arqui.billing.infrastructure." + adapter + "..")
                            .should().dependOnClassesThat()
                            .resideInAPackage("es.ugarrio.arqui.billing.infrastructure." + other + "..")
                            .because("los adapters solo se hablan a través de ports de application")
                            .check(billingClasses);
                }
            }
        }
    }

    // ---------------------------------------------------------------- naming

    private static final String PORT_OUT_PACKAGE = "es.ugarrio.arqui.billing.application.port.out..";

    /** Prefijos de tecnología admitidos para adapters de salida en este micro (§5). */
    private static final List<String> APPROVED_ADAPTER_PREFIXES = List.of("Jdbc", "OpenPdf");

    /**
     * D-12: la versión anterior acotaba por PAQUETE (infrastructure.persistence.adapter..), así
     * que un adaptador fuera de ahí escapaba — es justo lo que le pasaba al renderer de PDF, que
     * vive en el submódulo -pdf: al aplicar esta regla apareció con el nombre real
     * "OpenPdfInvoiceRenderer" en vez de "OpenPdfInvoicePdfRenderer" (le faltaba "Pdf" del
     * nombre del puerto InvoicePdfRenderer); renombrado en el mismo cambio. Esta regla
     * selecciona por LO QUE IMPLEMENTA (cualquier interfaz de application.port.out..), no por la
     * ubicación, y exige el nombre exacto <Tecnología><Puerto>, no solo un prefijo.
     */
    @Test
    void outputAdaptersAreNamedWithTechnologyFirst() {
        classes().that().resideInAPackage("es.ugarrio.arqui.billing.infrastructure..")
                .and().areNotInterfaces()
                .and().implement(resideInAPackage(PORT_OUT_PACKAGE))
                .should(nameExactlyMatchTechnologyPlusPort())
                .check(billingClasses);
    }

    private static ArchCondition<JavaClass> nameExactlyMatchTechnologyPlusPort() {
        return new ArchCondition<>("llamarse <Tecnología><NombreDelPuerto> (§5)") {
            @Override
            public void check(JavaClass adapter, ConditionEvents events) {
                var outPorts = adapter.getRawInterfaces().stream()
                        .filter(resideInAPackage(PORT_OUT_PACKAGE))
                        .toList();
                boolean matches = outPorts.stream().anyMatch(port -> APPROVED_ADAPTER_PREFIXES.stream()
                        .anyMatch(prefix -> adapter.getSimpleName().equals(prefix + port.getSimpleName())));
                String expected = outPorts.stream()
                        .flatMap(port -> APPROVED_ADAPTER_PREFIXES.stream().map(prefix -> prefix + port.getSimpleName()))
                        .collect(Collectors.joining(" o "));
                events.add(new SimpleConditionEvent(adapter, matches,
                        adapter.getSimpleName() + " debería llamarse " + expected + ", no "
                                + adapter.getSimpleName()));
            }
        };
    }

    @Test
    void outputPortsHaveNoPortSuffixOrTechnologyName() {
        noClasses().that().resideInAPackage(PORT_OUT_PACKAGE)
                .and().areInterfaces()
                .should().haveSimpleNameEndingWith("Port")
                .orShould().haveNameMatching(".*(Jdbc|Redis|Rest|Http|Kafka|Mongo|OpenPdf).*")
                .because("el puerto de salida es capacidad de negocio, nunca tecnología ni el sufijo "
                        + "Port/OutPort (§6.2 regla 8)")
                .check(billingClasses);
    }

    @Test
    void useCaseImplementationsFollowTheApprovedNaming() {
        classes().that().resideInAPackage("es.ugarrio.arqui.billing.application..usecase..")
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
                .and().resideInAPackage("es.ugarrio.arqui.billing.infrastructure.persistence.repository..")
                .should().haveSimpleNameStartingWith("SpringData")
                .because("el repo interno no es el port: SpringData<Feature>Repository")
                .check(billingClasses);
    }

    @Test
    void controllersDependOnPortsInNotOnUseCaseImplementations() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.billing.infrastructure.rest..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.billing.application..usecase..")
                .because("los controllers invocan el port in (interfaz), nunca la implementación")
                .check(billingClasses);
    }
}
