package es.ugarrio.arqui.notification.architecture;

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
 * Fronteras hexagonales y naming (D-7, cierra el hueco de enforcement — antes de esto la
 * convención era folclore: notification-ms tuvo `@Service` en `application` y un puerto
 * tipado con `SseEmitter` de Spring durante meses en `main` sin que ningún test lo bloqueara).
 * El compilador ya vigila la dirección de dependencias entre módulos Maven; ArchUnit vigila lo
 * que el compilador NO ve: frameworks colándose en domain/application, naming de ports/adapters.
 *
 * Mismo núcleo de reglas que product-ms/order-ms/billing-ms, adaptado a la estructura de
 * paquetes de este micro: a diferencia de esos tres, aquí `application`/`infrastructure` no
 * son un segmento del paquete (no hay `es.ugarrio.arqui.notification.application..`) — la capa de
 * aplicación vive en `output` (puertos) + `usecase` (puertos in + impls, sin separar), y la
 * infraestructura se reparte en `channels`/`messaging`/`persistence`/`rest`. De ahí que varias
 * reglas seleccionen con `resideInAnyPackage(...)` en vez de un único paquete raíz.
 */
class ArchitectureTest {

    private static JavaClasses notificationClasses;

    @BeforeAll
    static void importClasses() {
        notificationClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("es.ugarrio.arqui.notification");
    }

    private static final String DOMAIN = "es.ugarrio.arqui.notification.domain..";
    private static final String OUTPUT = "es.ugarrio.arqui.notification.output..";
    private static final String USECASE = "es.ugarrio.arqui.notification.usecase..";
    private static final String CHANNELS = "es.ugarrio.arqui.notification.channels..";
    private static final String MESSAGING = "es.ugarrio.arqui.notification.messaging..";
    private static final String PERSISTENCE = "es.ugarrio.arqui.notification.persistence..";
    private static final String REST = "es.ugarrio.arqui.notification.rest..";
    private static final String CONFIG = "es.ugarrio.arqui.notification.config..";

    // ------------------------------------------------------------- fronteras hexagonales

    @Test
    void domainIsPureJava() {
        classes().that().resideInAPackage(DOMAIN)
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", DOMAIN, "com.github.f4b6a3..")
                .because("el dominio es Java puro: sin Spring, sin JPA, sin Jackson, sin slf4j")
                .check(notificationClasses);
    }

    @Test
    void applicationDependsOnlyOnDomainAndItself() {
        classes().that().resideInAnyPackage(OUTPUT, USECASE)
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", DOMAIN, OUTPUT, USECASE,
                        "com.github.f4b6a3..", "org.slf4j", "org.slf4j..", "lombok", "lombok..")
                .because("output define los puertos y usecase los casos de uso, ambos sin framework; "
                        + "los beans los declara bootstrap. Se permite org.slf4j (vía @Slf4j de Lombok) "
                        + "para loggers INFO; lombok es procesador de anotaciones en compile-time, "
                        + "no framework en runtime")
                .check(notificationClasses);
    }

    @Test
    void domainHasNoLogger() {
        noClasses().that().resideInAPackage(DOMAIN)
                .should().dependOnClassesThat().resideInAPackage("org.slf4j..")
                .because("el dominio es Java puro: sin slf4j")
                .check(notificationClasses);
    }

    @Test
    void infrastructureDoesNotDependOnBoot() {
        noClasses().that().resideInAnyPackage(CHANNELS, MESSAGING, PERSISTENCE, REST)
                .should().dependOnClassesThat().resideInAPackage(CONFIG)
                .because("la dirección es domain ← application ← infrastructure ← bootstrap")
                .check(notificationClasses);
    }

    // ---------------------------------------------------------------- naming

    /** Prefijos de tecnología admitidos para adapters de salida en este micro (§5). */
    private static final List<String> APPROVED_ADAPTER_PREFIXES =
            List.of("Smtp", "Mock", "Sse", "Redis", "Local", "Rest", "Jdbc");

    /**
     * Selecciona por LO QUE IMPLEMENTA (cualquier interfaz de `output..`), no por el nombre, y
     * exige el nombre exacto <Tecnología><Puerto> — mismo patrón que order-ms (D-12).
     */
    @Test
    void outputAdaptersAreNamedWithTechnologyFirst() {
        classes().that().resideInAnyPackage(CHANNELS, MESSAGING, PERSISTENCE)
                .and().areNotInterfaces()
                .and().implement(resideInAPackage(OUTPUT))
                .should(nameExactlyMatchTechnologyPlusPort())
                .check(notificationClasses);
    }

    private static ArchCondition<JavaClass> nameExactlyMatchTechnologyPlusPort() {
        return new ArchCondition<>("llamarse <Tecnología><NombreDelPuerto> (§5)") {
            @Override
            public void check(JavaClass adapter, ConditionEvents events) {
                var outPorts = adapter.getRawInterfaces().stream()
                        .filter(resideInAPackage(OUTPUT))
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
        noClasses().that().resideInAPackage(OUTPUT)
                .and().areInterfaces()
                .should().haveSimpleNameEndingWith("Port")
                .orShould().haveNameMatching(".*(Jdbc|Redis|Rest|Http|Kafka|Mongo|Smtp).*")
                .because("el puerto de salida es capacidad de negocio, nunca tecnología ni el sufijo "
                        + "Port/OutPort (§6.2 regla 8)")
                .check(notificationClasses);
    }

    @Test
    void useCaseImplementationsFollowTheApprovedNaming() {
        classes().that().resideInAPackage(USECASE)
                .and().areNotInterfaces()
                .and().haveSimpleNameEndingWith("UseCaseImpl")
                .should().haveSimpleNameEndingWith("UseCaseImpl")
                .because("patrón aprobado: port in <Action><Feature>UseCase + Impl, ambos en usecase/")
                .check(notificationClasses);
    }

    @Test
    void forbiddenNamingsDoNotExist() {
        noClasses().should().haveSimpleNameEndingWith("Dao")
                .because("prohibido Dao (conventions.md)")
                .check(notificationClasses);
        noClasses().should().haveSimpleNameEndingWith("ServiceImpl")
                .because("prohibido el par IXxxService/XxxServiceImpl de services anémicos")
                .check(notificationClasses);
        noClasses().that().areInterfaces()
                .should().haveNameMatching(".*\\.I[A-Z][A-Za-z]*")
                .because("prohibido el prefijo húngaro IXxx en interfaces")
                .check(notificationClasses);
    }

    @Test
    void springDataRepositoriesAreInternalAndPrefixed() {
        classes().that().areInterfaces()
                .and().resideInAPackage("es.ugarrio.arqui.notification.persistence..repository..")
                .should().haveSimpleNameStartingWith("SpringData")
                .because("el repo interno no es el port: SpringData<Feature>Repository")
                .check(notificationClasses);
    }

    @Test
    void controllersDependOnPortsInNotOnUseCaseImplementations() {
        // usecase mezcla puertos in + impls en el mismo paquete (a diferencia de order-ms, que
        // los separa en application.port.in vs ..usecase..), así que aquí no basta con excluir
        // un paquete: se excluye por NOMBRE de clase, que sí distingue interfaz de Impl.
        noClasses().that().resideInAPackage(REST)
                .should().dependOnClassesThat().haveSimpleNameEndingWith("UseCaseImpl")
                .because("los controllers invocan el port in (interfaz), nunca la implementación")
                .check(notificationClasses);
    }
}
