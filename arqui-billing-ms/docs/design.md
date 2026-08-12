# Diseño técnico — `billing-ms` (fase 4, segundo incremento: facturación)

> **ARCH-21 (2026-07-12).** Diseño sobre [analysis.md](analysis.md) (invariantes I-1…I-8,
> asunciones F4B-A1…A7). Escrito para que **otro agente implemente el micro completo desde
> estos dos docs**, sin la conversación original. Decisiones numeradas D-1…D-8.
>
> Regla de lectura: lo que no se menciona aquí sigue las convenciones del monorepo
> ([docs/conventions.md](../../docs/conventions.md), [docs/architecture.md](../../docs/architecture.md),
> [docs/messaging-patterns.md](../../docs/messaging-patterns.md)) y el patrón de consumer de
> notification-ms (fase 3) — copiar patrón, no inventar.

---

## 0. Instrucciones para el agente implementador

- **Prerrequisito**: `claude/fase4-coupons` mergeada a `main` (billing consume `OrderPaid`
  v2 con `discount`). Crear rama `claude/fase4-billing` desde `main` actualizado.
- **Agente**: `dev-backend-boot4` para application/infrastructure/bootstrap; el módulo domain
  sigue este diseño al pie de la letra (§3) — está completamente especificado.
- **Stack**: Java 25 · Spring Boot 4.1 · Spring Data JDBC · records y código explícito;
  Lombok solo `@Slf4j` en `application`/`infrastructure` (decisión 2026-08-10, supersede el
  "sin Lombok" de esta sección — `domain` sigue sin ninguna anotación de Lombok). Raíz de
  paquetes `es.ugarrio.arqui.billing`. Puerto **:8086**. BD lógica **`billingdb`**.
- **Estructura aprobada (PO 2026-07-06/11)**: estilo user-ms — domain solo modelo puro;
  ports en `application/port/in|out`; casos de uso por feature (`usecase` + `command`);
  `XxxUseCaseImpl`; infrastructure SIEMPRE en submódulos Maven. Referencias vivas:
  `arqui-product-ms/docs/design.md` §4.1 y order-ms.
- **Qué NO hacer** (decisiones ya tomadas, no reabrirlas): ni outbox/producer (nadie
  consume `InvoiceIssued`), ni almacenar PDFs, ni llamadas síncronas a otros micros en la
  emisión, ni endpoints de mutación de facturas, ni JPA, ni mediator/CQRS.
- Orden de trabajo en §10. Cada paso deja el build en verde antes del siguiente.

## 1. Módulos Maven

```
arqui-billing-ms/
├── arqui-billing-ms-domain                       Invoice + VOs (sin Spring)
├── arqui-billing-ms-application                  use cases + ports in/out
├── arqui-billing-ms-infrastructure-persistence-jdbc   Spring Data JDBC (billingdb) + numeración
├── arqui-billing-ms-infrastructure-messaging     consumer OrderPaid (patrón notification-ms)
├── arqui-billing-ms-infrastructure-rest          controllers API-first (codegen OpenAPI aquí:
│                                                 solo -rest consume los DTOs)
├── arqui-billing-ms-infrastructure-pdf           renderizador PDF (OpenPDF)
└── arqui-billing-ms-bootstrap                    arranque, config, seguridad, Liquibase
```

## 2. Paquetes

```
es.ugarrio.arqui.billing.domain/            Invoice, InvoiceNumber, InvoiceLine, TaxLine,
                                     DiscountSnapshot, SellerSnapshot, InvoiceId + excepciones
es.ugarrio.arqui.billing.application/
  port/in/                           IssueInvoiceUseCase, GetInvoiceUseCase,
                                     ListInvoicesUseCase, RenderInvoicePdfUseCase
  port/out/                          InvoiceRepository, InvoiceNumberSequence,
                                     InvoicePdfRenderer, SellerInfoProvider
  invoicing/usecase|command/         IssueInvoiceUseCaseImpl (+ IssueInvoiceCommand)
  query/usecase/                     Get/List/RenderPdf impls
```

## 3. Dominio (D-1)

| Elemento | Forma | Por qué |
|---|---|---|
| `Invoice` | clase con factoría `issue(...)` + `reconstitute(...)`; **cero métodos de mutación** | root inmutable por I-3; clase (no record) por coherencia de reconstitución con los demás roots del monorepo |
| `InvoiceNumber` | record `(String series, long number)` con compact constructor (`series` no vacía, `number > 0`); `formatted()` → `"F2026-000123"` | VO con invariante real |
| `InvoiceLine` | record `(productId, sku, name, quantity, Money unitPrice)` | snapshot literal de la línea del evento (I-4); `type/digitalAssetRef` del evento NO se copian — irrelevantes para la factura |
| `TaxLine` | record `(BigDecimal ratePct, Money base, Money tax)` | espejo de `taxBreakdown` del evento |
| `DiscountSnapshot` | record `(code, type, value, Money amount)`, opcional en `Invoice` | espejo del bloque `discount` de v2 |
| `SellerSnapshot` | record `(legalName, taxId, address)` | congelado por factura — si la config cambia, las emitidas no (analysis §5) |
| `InvoiceId` | record UUID v7 | como el resto del monorepo |

- `issue(...)` valida coherencia mínima: líneas no vacías, total > 0, moneda única en todos
  los `Money`. **No recalcula ni verifica la aritmética del evento** (I-4: copia literal;
  la fuente de verdad del cálculo es order-ms).
- `issuedAt` (emisión) y `paidAt` (del evento) son campos distintos y ambos figuran.
- Sin `pullDomainEvents()`: no se publica nada (analysis §5).

## 4. Persistencia y numeración (D-2 — la decisión con más miga)

### Esquema `billingdb` (Liquibase, convención [docs/liquibase.md](../../docs/liquibase.md))

```sql
invoice (
  id uuid PK, series varchar NOT NULL, number bigint NOT NULL,
  order_id uuid NOT NULL UNIQUE,            -- I-2
  user_id uuid NOT NULL,                    -- solo autorización (I-5)
  issued_at timestamptz NOT NULL, paid_at timestamptz NOT NULL,
  currency char(3) NOT NULL, total numeric(12,2) NOT NULL, tax_total numeric(12,2) NOT NULL,
  discount_code varchar NULL, discount_type varchar NULL,
  discount_value numeric(12,2) NULL, discount_amount numeric(12,2) NULL,
  seller_legal_name varchar NOT NULL, seller_tax_id varchar NOT NULL, seller_address varchar NOT NULL,
  UNIQUE (series, number)                   -- I-1, cinturón además del contador
)
invoice_line     (invoice_id FK, line_no int, product_id uuid, sku, name, quantity int,
                  unit_price numeric(12,2), PK (invoice_id, line_no))
invoice_tax_line (invoice_id FK, rate_pct numeric(5,2), base numeric(12,2), tax numeric(12,2),
                  PK (invoice_id, rate_pct))
invoice_series   (series varchar PK, last_number bigint NOT NULL)
processed_events (event_id uuid PK, processed_at timestamptz NOT NULL)
```

`Invoice` es un agregado JDBC único: `invoice` + `invoice_line` + `invoice_tax_line` se
cargan/salvan juntos (colecciones anidadas de Spring Data JDBC). Sin `@Version`: el
agregado es insert-only, no hay escrituras concurrentes sobre una factura.

### Numeración sin huecos (I-1)

Port out `InvoiceNumberSequence.next(String series)` implementado con:

```sql
INSERT INTO invoice_series (series, last_number) VALUES (?, 0) ON CONFLICT DO NOTHING;
SELECT last_number FROM invoice_series WHERE series = ? FOR UPDATE;
UPDATE invoice_series SET last_number = last_number + 1 WHERE series = ?;
```

**dentro de la MISMA transacción** que inserta la factura y marca el evento procesado.

- **Por qué no `SEQUENCE` de Postgres**: las sequences no participan del rollback — un
  fallo tras `nextval` deja hueco, y el hueco viola I-1. El `FOR UPDATE` serializa la
  emisión por serie; con el throughput de una tienda de campaña es coste cero, y es el
  mismo patrón de lock pesimista que promotion usa para el límite de usos del cupón.
- Serie del año de emisión en Europe/Madrid: `"F" + Year.now(EUROPE_MADRID)` (I-8).

## 5. Consumer `OrderPaid` (D-3 — calcar notification-ms fase 3)

- Topic `arqui.order.events`, grupo `billing-ms`, **`auto-offset-reset: latest`**
  (F4B-A2: sin retroactividad).
- Acepta `schemaVersion` **1 y 2** (deserialización manual `JsonMapper` contra copia de los
  JSON Schema de [arqui-order-ms/contracts/](../../arqui-order-ms/contracts/), con test de
  contrato — patrón messaging-patterns.md). `schemaVersion` desconocida o payload inválido
  → **DLQ `arqui.billing.dlq.order-events`** con ack (no tumba el consumer).
- `OrderExpired` → ack e ignorar.
- Flujo por evento, en **una transacción** (`IssueInvoiceUseCaseImpl`):
  1. dedupe por `eventId` en `processed_events` (I-7) — visto: ack y fin;
  2. defensa doble: si ya existe factura del `order_id` (I-2), marcar procesado y fin;
  3. `InvoiceNumberSequence.next(serie)` → `Invoice.issue(...)` → `InvoiceRepository.save`;
  4. insert en `processed_events`.
  Rollback de cualquier paso deshace todo: ni número consumido ni evento marcado.

## 6. API REST (D-4) — API-first

Spec OpenAPI en el micro (codegen en `-rest`, como product-ms; los controllers implementan
las interfaces generadas). Endpoints, todos bajo JWT:

| Método y ruta | Quién | Qué |
|---|---|---|
| `GET /api/invoices/by-order/{orderId}` | dueño o gestor | factura del pedido; 404 si aún no emitida (la web lo trata como "generándose") |
| `GET /api/invoices/{invoiceId}` | dueño o gestor | detalle |
| `GET /api/invoices/{invoiceId}/pdf` | dueño o gestor | `application/pdf`, `Content-Disposition: attachment; filename="F2026-000123.pdf"` |
| `GET /api/invoices?page=&size=` | solo gestor | listado paginado (CMS), orden por emisión desc |

- **Dueño** = `sub` del JWT == `user_id` de la factura. **Gestor** = el mismo rol que el
  CMS usa para productos/cupones (verificar el nombre exacto en user-ms al implementar).
  Denegación de dueño ajeno → 404 (no filtrar existencia), gestor sin rol → 403.
- Resource server contra el JWKS de user-ms, como todos
  (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`, fetch lazy). **Sin rutas
  públicas** en este micro.

## 7. PDF (D-5) y emisor (D-6)

- Port out `InvoicePdfRenderer.render(Invoice) → byte[]`, adapter en `-pdf` con
  **OpenPDF** (licencia LGPL/MPL — descartado iText por AGPL). Plantilla programática
  simple: cabecera emisor, número y fechas, tabla de líneas, descuento si existe, desglose
  de IVA, total. Generación **bajo demanda** en cada descarga (F4B-A4, I-6): los datos son
  inmutables → el render es determinista y regenerable; no se persiste binario.
- Datos del emisor por configuración tipada (`@ConfigurationProperties`, prefijo
  `billing.seller`: `legal-name`, `tax-id`, `address`) expuesta por el port out
  `SellerInfoProvider` (F4B-A5). Valores demo en `application.yml`; se congelan en cada
  factura al emitir.

## 8. Integración en la plataforma (D-7)

| Pieza | Cambio |
|---|---|
| gateway | ruta `/api/invoices/** → billing-ms :8086`, sin rewrite, JWT en el edge como el resto; sin rutas públicas |
| `docker/postgres/init` | BD lógica `billingdb` |
| compose / `start-all.sh` | añadir billing-ms :8086 |
| Observabilidad | `logback-spring.xml` común + patrón unificado; **gotcha Boot 4**: `spring-boot-micrometer-tracing-opentelemetry` Y `micrometer-tracing-bridge-otel` (sin el bridge el tracer falla en silencio — architecture.md) |
| Docs | `arqui-billing-ms/AGENTS.md` (calcar formato de order-ms), actualizar tabla y topología de [docs/architecture.md](../../docs/architecture.md) y mapa de [AGENTS.md](../../AGENTS.md) raíz; colección postman |

## 9. Frontends (D-8)

- **web** (detalle de pedido, estados PAID/SHIPPED/DELIVERED): sección "Factura" —
  `GET /api/invoices/by-order/{orderId}`; 200 → número + botón de descarga del PDF;
  404 → "Factura generándose…" con reintento (polling suave o botón refrescar).
  Consistencia eventual explícita: segundos entre pago y factura.
- **CMS**: página "Facturas" — listado paginado (número, fecha, pedido, total, descuento)
  + descarga PDF. Solo lectura: **sin acciones de edición** (I-3).

## 10. Orden de implementación

Cada paso compila y pasa tests antes del siguiente. TDD donde haya lógica.

1. **Scaffold**: multi-módulo §1, bootstrap vacío arrancando en :8086, `billingdb` en
   postgres/init, Liquibase con el esquema §4, resource server JWT (401/200 verificable).
2. **Dominio** (§3) con tests unitarios puros: `issue` feliz, validaciones, moneda mixta
   rechazada, formato de `InvoiceNumber`.
3. **Application**: `IssueInvoiceUseCaseImpl` (tx §5.4) + queries; ports out mockeados.
4. **Persistence**: adapter JDBC + `InvoiceNumberSequence`; **test Testcontainers clave**:
   N emisiones concurrentes → números 1..N sin huecos ni duplicados; unique de `order_id`.
5. **Messaging**: consumer + dedupe + DLQ; tests de contrato contra los schemas v1/v2 de
   order-ms; reentrega del mismo evento no duplica.
6. **REST + PDF**: codegen OpenAPI, controllers, autorización dueño/gestor (tests 200/403/404),
   render PDF (smoke: bytes válidos, texto extraíble contiene el número).
7. **ArchUnit**: enforcement hexagonal estándar del monorepo (domain sin Spring, adapters
   no se cruzan, ports solo en application).
8. **Plataforma** (§8): gateway, compose, tracing, docs.
9. **Frontends** (§9): web + CMS.
10. **E2E — criterio de hecho** (analysis §8): dos compras en vivo → `F2026-N` y
    `F2026-(N+1)` descargables; gestor las ve en CMS; replay no duplica.
