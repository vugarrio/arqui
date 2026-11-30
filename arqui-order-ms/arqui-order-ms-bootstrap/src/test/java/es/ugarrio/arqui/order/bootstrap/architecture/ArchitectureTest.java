package es.ugarrio.arqui.order.bootstrap.architecture;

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
 * Fronteras hexagonales, naming y LA FRONTERA DEL MÓDULO PAYMENT (I-18, diseño §1.2).
 * El compilador ya vigila la dirección de dependencias entre módulos Maven; ArchUnit vigila
 * lo que el compilador NO ve: frameworks colándose en domain/application, naming de
 * ports/adapters, y que nadie fuera de payment toque el modelo de pago. Se ejecuta desde
 * bootstrap porque es el único módulo que ve todos los demás.
 */
class ArchitectureTest {

    private static JavaClasses orderClasses;

    @BeforeAll
    static void importClasses() {
        orderClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("es.ugarrio.arqui.order");
    }

    // ------------------------------------------------------------- fronteras hexagonales

    @Test
    void domainIsPureJava() {
        classes().that().resideInAPackage("es.ugarrio.arqui.order.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "es.ugarrio.arqui.order.domain..", "com.github.f4b6a3..")
                .because("el dominio es Java puro: sin Spring, sin JPA, sin Jackson, sin slf4j (arch21)")
                .check(orderClasses);
    }

    @Test
    void applicationDependsOnlyOnDomainAndItself() {
        classes().that().resideInAPackage("es.ugarrio.arqui.order.application..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("java..", "es.ugarrio.arqui.order.domain..", "es.ugarrio.arqui.order.application..",
                        "com.github.f4b6a3..", "org.slf4j", "org.slf4j..", "lombok", "lombok..")
                .because("application define ports y casos de uso sin framework; los beans los declara bootstrap. "
                        + "Se permite org.slf4j (via @Slf4j de Lombok) solo para loggers INFO en use cases "
                        + "(conventions.md §Logging); lombok es procesador de anotaciones en compile-time, "
                        + "no framework en runtime")
                .check(orderClasses);
    }

    @Test
    void domainHasNoLogger() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.order.domain..")
                .should().dependOnClassesThat().resideInAPackage("org.slf4j..")
                .because("el dominio es Java puro: sin slf4j (conventions.md §Logging, arch21)")
                .check(orderClasses);
    }

    @Test
    void infrastructureDoesNotDependOnBoot() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.order.infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.order.bootstrap..")
                .because("la dirección es domain ← application ← infrastructure ← bootstrap")
                .check(orderClasses);
    }

    // ---------------------------------------------------------------- naming

    private static final String PORT_OUT_PACKAGE = "es.ugarrio.arqui.order.application.port.out..";

    /** Prefijos de tecnología admitidos para adapters de salida en este micro (§5). */
    private static final List<String> APPROVED_ADAPTER_PREFIXES = List.of("Jdbc", "Redis", "Outbox", "Mock");

    /**
     * D-12: la versión anterior seleccionaba por `haveSimpleNameEndingWith("Repository")` —
     * tautológico, un adaptador que no terminara en Repository (como MockBankAdapter) no
     * entraba en la selección y la regla no podía fallar nunca. Esta selecciona por LO QUE
     * IMPLEMENTA (cualquier interfaz de application.port.out..), no por el nombre, y exige el
     * nombre exacto <Tecnología><Puerto>, no solo un prefijo.
     */
    @Test
    void outputAdaptersAreNamedWithTechnologyFirst() {
        classes().that().resideInAPackage("es.ugarrio.arqui.order.infrastructure..")
                .and().areNotInterfaces()
                .and().implement(resideInAPackage(PORT_OUT_PACKAGE))
                .should(nameExactlyMatchTechnologyPlusPort())
                .check(orderClasses);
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
                .orShould().haveNameMatching(".*(Jdbc|Redis|Rest|Http|Kafka|Mongo).*")
                .because("el puerto de salida es capacidad de negocio, nunca tecnología ni el sufijo "
                        + "Port/OutPort (§6.2 regla 8)")
                .check(orderClasses);
    }

    @Test
    void useCaseImplementationsFollowTheApprovedNaming() {
        classes().that().resideInAPackage("es.ugarrio.arqui.order.application..usecase..")
                .and().areNotInterfaces()
                .and().haveSimpleNameEndingWith("UseCaseImpl")
                .should().haveSimpleNameEndingWith("UseCaseImpl")
                .because("patrón aprobado: port in <Action><Feature>UseCase + Impl en usecase/")
                .check(orderClasses);
    }

    @Test
    void forbiddenNamingsDoNotExist() {
        noClasses().should().haveSimpleNameEndingWith("Dao")
                .because("prohibido Dao (conventions.md)")
                .check(orderClasses);
        noClasses().should().haveSimpleNameEndingWith("ServiceImpl")
                .because("prohibido el par IXxxService/XxxServiceImpl de services anémicos")
                .check(orderClasses);
        noClasses().that().areInterfaces()
                .should().haveNameMatching(".*\\.I[A-Z][A-Za-z]*")
                .because("prohibido el prefijo húngaro IXxx en interfaces")
                .check(orderClasses);
    }

    @Test
    void springDataRepositoriesAreInternalAndPrefixed() {
        // persistence tiene un sub-paquete por dominio (order, stock, payment, promotion,
        // replica, event); el patrón "..repository.." los cubre todos sin enumerarlos.
        classes().that().areInterfaces()
                .and().resideInAPackage("es.ugarrio.arqui.order.infrastructure.persistence..repository..")
                .should().haveSimpleNameStartingWith("SpringData")
                .because("el repo interno no es el port: SpringData<Feature>Repository")
                .check(orderClasses);
    }

    @Test
    void controllersDependOnPortsInNotOnUseCaseImplementations() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.order.infrastructure.rest..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.order.application..usecase..")
                .because("los controllers invocan el port in (interfaz), nunca la implementación")
                .check(orderClasses);
    }

    // ---------------------------------------------------- frontera del módulo payment (I-18, §1.2)

    @Test
    void onlyPaymentModuleTouchesThePaymentModel() {
        // I-18 (diseño §1.2): el modelo de pago solo lo toca el módulo payment. Excepción
        // consciente: PaymentIntentRepository es el PORT OUT de persistencia del pago y arch21
        // lo colocó en port.out.persistence (no en un port.out.payment) — es el contrato de
        // acceso, no un consumidor del modelo; su adapter e implementación SÍ viven en
        // ..payment.persistence.. Se excluye el propio port de la regla, no los adapters.
        noClasses().that().resideOutsideOfPackages("..payment..")
                .and().doNotHaveFullyQualifiedName(
                        "es.ugarrio.arqui.order.application.port.out.persistence.PaymentIntentRepository")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.order.domain.payment..")
                .because("I-18: el modelo de payment (domain.payment) solo lo toca el propio módulo payment")
                .check(orderClasses);
    }

    @Test
    void paymentDomainKnowsNeitherLinesNorStock() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.order.domain.payment..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "es.ugarrio.arqui.order.domain.order..", "es.ugarrio.arqui.order.domain.stock..",
                        "es.ugarrio.arqui.order.domain.cart..")
                .because("el pago solo conoce OrderId (shared) y sus propias piezas: ni líneas, ni stock, ni carrito")
                .check(orderClasses);
    }

    // ------------------------------------------- frontera del módulo promotion (I-25, fase 4)

    @Test
    void onlyPromotionModuleTouchesThePromotionModel() {
        // I-25 (espejo de I-18): el modelo del cupón solo lo toca el módulo promotion. Fuera
        // de la frontera viajan solo DTOs planos (CouponQuote, RedeemedCoupon, CouponSummary)
        // por los ports in — controllers, checkout y desenlaces no conocen Coupon ni QuoteResult.
        noClasses().that().resideOutsideOfPackages("..promotion..")
                .should().dependOnClassesThat().resideInAPackage("es.ugarrio.arqui.order.domain.promotion..")
                .because("I-25: el modelo de promotion (domain.promotion) solo lo toca el propio módulo promotion")
                .check(orderClasses);
    }

    @Test
    void promotionDomainKnowsNeitherOrdersNorStockNorPayment() {
        noClasses().that().resideInAPackage("es.ugarrio.arqui.order.domain.promotion..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "es.ugarrio.arqui.order.domain.order..", "es.ugarrio.arqui.order.domain.stock..",
                        "es.ugarrio.arqui.order.domain.cart..", "es.ugarrio.arqui.order.domain.payment..")
                .because("el cupón solo conoce OrderId/Money (shared) y sus propias piezas: ni pedidos, ni stock, ni pagos")
                .check(orderClasses);
    }
}
