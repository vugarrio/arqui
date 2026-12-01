# AGENTS.md — arqui-product-ms

Fuente de verdad de ficha de producto y precio de la tienda: primer microservicio nuevo de
la fase 1 (ver [../docs/architecture.md](../docs/architecture.md#ampliación-tienda--estado-real-por-fases-0-6-implementadas)).
**Stack:** Java 25 · Spring Boot 4.1.x · Maven multi-módulo · paquetes `es.ugarrio.arqui.product`.
Convenciones comunes del monorepo: [../docs/conventions.md](../docs/conventions.md) (no se
repiten aquí).

## Módulos

| Módulo | Qué contiene |
|---|---|
| `arqui-product-ms-domain` | Java puro: agregado `Product`, VOs (`Sku`, `Money`, `PricePeriod`...), `ProductStatus`/`ProductEvent` sellados, excepciones de dominio. **Sin ports** — territorio exclusivo de arch21. |
| `arqui-product-ms-application` | ports `in`/`out` (estilo `arqui-user-ms`, sin mediator ni CQRS) + casos de uso por feature (`product/usecase`, `product/command`) |
| `arqui-product-ms-infrastructure` | POM agregador con un submódulo por adapter: `-persistence` (Spring Data JDBC), `-messaging` (outbox + relay a Kafka), `-rest` (OpenAPI codegen + controllers) |
| `arqui-product-ms-bootstrap` | arranque, wiring transaccional, seguridad, `application*.yml` (:8085), Liquibase |

## Contexto por tarea

- Bounded context, Event Storming, invariantes de negocio → [docs/analysis.md](docs/analysis.md)
- Diseño técnico: estructura de módulos, agregado, outbox, API, integración → [docs/design.md](docs/design.md)
- Contrato REST → [arqui-product-ms-infrastructure/arqui-product-ms-infrastructure-rest/src/main/resources/openapi/product-api.yaml](arqui-product-ms-infrastructure/arqui-product-ms-infrastructure-rest/src/main/resources/openapi/product-api.yaml)
- Contratos de eventos versionados (JSON Schema) → [contracts/](contracts/)

## Reglas de oro del micro

- El módulo `domain` es territorio de arch21: agentes de implementación no lo tocan.
- **Sin Mediator/bus de comandos-queries y sin ports en `domain`** — rechazados
  explícitamente al comparar con catalog-ms (ver [docs/design.md](docs/design.md#41-ports-naming-estricto-de-conventionsmd--viven-en-el-módulo-application)).
- **Spring Data JDBC, no JPA**. Lombok **solo `@Slf4j`** en `application`/`infrastructure`
  (decisión 2026-08-10, supersede el "sin Lombok" del PO 2026-07-06/11 citado aquí antes);
  `domain` sigue sin ninguna anotación de Lombok — lo vigila `domainIsPureJava` en ArchUnit.
- Publicación de eventos siempre vía **outbox** (misma transacción que el agregado); nunca
  publicar directo a Kafka desde un caso de uso.
- Masterdata (categoría/marca/IVA) se referencia **solo por id + réplica local**, nunca con
  llamada síncrona al servicio de masterdata, de una fase futura (regla dura de [design-drivers.md](../docs/design-drivers.md)).
- Evento de alta = `ProductPublished` (se emite al publicar, no al crear el borrador).
