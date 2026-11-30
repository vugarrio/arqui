# AGENTS.md — arqui-billing-ms

Facturación de la tienda: factura **simplificada inmutable** emitida automáticamente al
consumir `OrderPaid` (tercer consumer de `arqui.order.events`), fase 4 — segundo incremento
(ver [../docs/architecture.md](../docs/architecture.md)). Después de emitirse solo se
consulta (web: dueño; CMS: gestor) y se descarga en PDF **bajo demanda**.
**Stack:** Java 25 · Spring Boot 4.1.x · Maven multi-módulo · paquetes `es.ugarrio.arqui.billing` · REST :8086 · BD `billingdb`.
Convenciones comunes del monorepo: [../docs/conventions.md](../docs/conventions.md) (no se
repiten aquí).

## Módulos

| Módulo | Qué contiene |
|---|---|
| `arqui-billing-ms-domain` | Java puro: root `Invoice` (factoría `issue`/`reconstitute`, **cero métodos de mutación**), VOs `InvoiceNumber`, `InvoiceLine`, `TaxLine`, `DiscountSnapshot`, `SellerSnapshot`, `InvoiceId`, `Money`. **Sin ports** — territorio de arch21. |
| `arqui-billing-ms-application` | ports `in`/`out` + `IssueInvoiceUseCaseImpl` (emisión, transaccional) y queries (`Get`/`List`/`RenderPdf`) con la visibilidad dueño/gestor |
| `arqui-billing-ms-infrastructure` | POM agregador: `-persistence` (Spring Data JDBC + `JdbcInvoiceNumberSequence`), `-messaging` (consumer `OrderPaid` v1/v2 + DLQ), `-rest` (codegen OpenAPI + controller), `-pdf` (OpenPDF) |
| `arqui-billing-ms-bootstrap` | arranque, `BeanConfiguration` (frontera transaccional), seguridad JWT, `application*.yml` (:8086), Liquibase (5 tablas), ArchUnit |

## Contexto por tarea

- Alcance de v1, invariantes I-1..I-8, asunciones F4B-A1..A7 → [docs/analysis.md](docs/analysis.md)
- Diseño técnico: numeración sin huecos, consumer, API, PDF, decisiones D-1..D-8 → [docs/design.md](docs/design.md)
- Contrato REST → [arqui-billing-ms-infrastructure/arqui-billing-ms-infrastructure-rest/src/main/resources/openapi/billing-api.yaml](arqui-billing-ms-infrastructure/arqui-billing-ms-infrastructure-rest/src/main/resources/openapi/billing-api.yaml)
- Contratos que consume → [../arqui-order-ms/contracts/](../arqui-order-ms/contracts/) (OrderPaid v1/v2; el contract test valida contra ellos)

## Reglas de oro del micro

- El módulo `domain` es territorio de arch21: agentes de implementación no lo tocan.
- **La factura es inmutable (I-3)**: sin endpoints de mutación, sin updates en BD (el
  adapter inserta con `JdbcAggregateTemplate.insert()`, sin `@Version`). Toda corrección
  futura será una rectificativa (documento nuevo, fuera de v1).
- **Numeración sin huecos (I-1)**: `invoice_series` + `SELECT FOR UPDATE` en la MISMA
  transacción que la factura y `processed_events` — jamás una SEQUENCE de Postgres (no
  participa del rollback). La frontera transaccional la pone bootstrap (`BeanConfiguration`).
- **Copia literal del evento (I-4)**: billing NUNCA recalcula importes ni IVA contra
  precios vivos; la fuente de verdad del cálculo es order-ms.
- **Consumer bilingüe v1/v2** con dedupe por `eventId` (I-7) + defensa por `orderId`
  (I-2, UNIQUE en BD) y DLQ `arqui.billing.dlq.order-events`; `OrderExpired` se ignora
  con ack. `auto-offset-reset: latest` (F4B-A2: sin retroactividad).
- **PDF bajo demanda (I-6)**: proyección determinista de los datos persistidos; el binario
  no se guarda jamás. OpenPDF (iText descartado por AGPL).
- **Sin PII (I-5)**: la simplificada no lleva datos del cliente; `user_id` solo autoriza.
  Dueño ajeno → **404** (no se filtra existencia); listado sin `ROLE_ADMIN` → 403 en la
  SecurityFilterChain — **no usar `@PreAuthorize`** en el controller: method security lo
  proxifica y pierde los `@RequestMapping` de la interfaz generada.
- **No produce eventos** (nadie consume `InvoiceIssued` hoy): sin outbox/relay a propósito.
  Disparador para añadirlo: el primer consumidor real (p. ej. email con factura adjunta).
- Datos del emisor por configuración (`billing.seller`, F4B-A5), **congelados** en cada
  factura al emitir.
