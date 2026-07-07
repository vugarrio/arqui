# Análisis de negocio y dominio — product-ms (fase 1 tienda)

> **Entrada para arch21.** Análisis de dominio sin decisiones técnicas de implementación:
> ni stack, ni módulos, ni broker — eso es criterio del arquitecto. Aquí se define **qué es
> el negocio de producto**, sus fronteras, sus invariantes y sus eventos.
>
> Contexto evaluado contra: [../../docs/design-drivers.md](../../docs/design-drivers.md),
> [../../docs/architecture.md](../../docs/architecture.md) (sección "Ampliación tienda"),
> [../../docs/conventions.md](../../docs/conventions.md).

---

## 1. Bounded context: Producto

### Qué ES este contexto

product-ms es la **fuente de verdad de la ficha comercial y del precio de venta**. Todo lo
que un cliente ve al decidir la compra —nombre, descripción, imagen, tipo de producto,
precio— nace, cambia y muere aquí. El resto del sistema **replica** este dato vía eventos
(event-carried state transfer); nadie pregunta a product-ms en caliente durante una compra.

| Dentro del contexto | Fuera del contexto (y dónde vive) |
|---|---|
| Ficha de producto (nombre, descripción, imagen, atributos comerciales) | Stock y reservas → **order-ms** (transacción local en `orderdb`) |
| Precio de venta vigente y su historial | Carrito y pedidos → **order-ms** |
| Ciclo de vida comercial (borrador → publicado → descatalogado) | Precio de una línea de pedido → **order-ms** (snapshot al confirmar, jamás referencia al precio vivo) |
| Naturaleza física/digital y sus consecuencias comerciales | Taxonomía de categorías, tipos de IVA, marcas → **catalog-ms (masterdata)** |
| SKU (identidad comercial del producto) | Entrega del producto digital al cliente → **notification-ms** (product-ms solo guarda la referencia del artefacto) |
| Referencias a masterdata (por id + réplica local) | Datos geográficos / direcciones → catalog-ms (hoy) y user-ms |

### Frontera con catalog-ms redefinido

Verificado contra el dominio actual de catalog-ms
([../../arqui-catalog-ms/docs/domain-model.md](../../arqui-catalog-ms/docs/domain-model.md)):
hoy gestiona **solo referencia geográfica** (`Pais → ComunidadAutonoma → Provincia →
Localidad`, `TipoVia`). **No tiene productos**: no hay solape real ni nada que migrar de
código o datos hacia product-ms.

La redefinición de catalog-ms como masterdata comercial (categorías, tipos de IVA, marcas)
es **trabajo nuevo en catalog-ms**, no una partición de lo existente. Consecuencia para la
fase 1:

- La frontera conceptual es limpia desde el día 0: **product-ms nunca modela categorías,
  IVA ni marcas como entidades propias** — solo las referencia por id y mantiene réplica
  local de lectura (sección 6).
- [ASUNCIÓN] Los eventos `CategoryChanged` / `TaxRateChanged` de catalog-ms **no existirán
  al arrancar product-ms**. product-ms se diseña como consumidor de esos eventos desde el
  día 0, pero sus tablas de réplica se **siembran por migración** hasta que catalog-ms los
  publique. El diseño no cambia; solo el mecanismo de carga inicial.

```
┌──────────────────────────────┐         ┌──────────────────────────────┐
│  PRODUCTO (product-ms)       │  ids +  │  MASTERDATA (catalog-ms)     │
│  Aggregate: Product          │◄────────│  Categoría · TipoIVA · Marca │
│  ficha · precio · ciclo vida │ eventos │  (Published Language,        │
│                              │ (réplica│   nunca en camino crítico)   │
└──────────────┬───────────────┘  local) └──────────────────────────────┘
               │ ProductCreated/Updated · PriceChanged · ProductDiscontinued
               │ (Published Language, event-carried state transfer)
               ▼
┌──────────────────────────────┐         ┌──────────────────────────────┐
│  PEDIDOS (order-ms)          │         │  NOTIFICACIONES (futuro)     │
│  réplica local producto/     │         │  entrega producto digital    │
│  precio · stock · carrito    │         │  (consume OrderPaid, lee     │
└──────────────────────────────┘         │   referencia de artefacto)   │
                                         └──────────────────────────────┘
```

Relaciones del context map: product-ms es **upstream** (Open Host Service + Published
Language vía eventos) respecto a order-ms y notification-ms; es **downstream conformista**
respecto a catalog-ms masterdata (acepta su lenguaje de categorías/IVA/marcas tal cual,
no necesita ACL: es masterdata diseñado en casa, no un legacy).

---

## 2. Event Storming

### Timeline principal (ciclo de vida del producto)

```
 [Gestor CMS]                [product-ms]                        [Bus de eventos]
      │                           │                                     │
      ├─ CrearProducto ──────────►│ Product (BORRADOR)                  │
      │                           │  (sin evento externo: el borrador   │
      │                           │   es asunto interno del contexto)   │
      ├─ EditarProducto ─────────►│ Product (BORRADOR, editado)         │
      │                           │                                     │
      ├─ PublicarProducto ───────►│ Product (PUBLICADO)                 │
      │                           ├── ProductCreated ──────────────────►│──► order-ms
      │                           │                                     │    (crea réplica)
      ├─ EditarProducto ─────────►│ Product (PUBLICADO, ficha editada)  │
      │                           ├── ProductUpdated ──────────────────►│──► order-ms
      │                           │                                     │    (actualiza réplica)
      ├─ CambiarPrecio ──────────►│ Product (nuevo precio vigente)      │
      │                           ├── PriceChanged ────────────────────►│──► order-ms
      │                           │                                     │    (actualiza precio réplica)
      ├─ DescatalogarProducto ───►│ Product (DESCATALOGADO, terminal)   │
      │                           ├── ProductDiscontinued ─────────────►│──► order-ms
      │                           │                                     │    (marca no comprable)
```

### Timeline secundaria (consumo de masterdata)

```
 [catalog-ms]                        [product-ms]
      │                                   │
      ├─ CategoryChanged ────────────────►│ POLICY: actualizar réplica md_categoria
      ├─ TaxRateChanged ─────────────────►│ POLICY: actualizar réplica md_tipo_iva
      ├─ BrandChanged [propuesto] ───────►│ POLICY: actualizar réplica md_marca
```

[ASUNCIÓN] `BrandChanged` no aparece en architecture.md (solo Category/TaxRate); si
catalog-ms gestiona marcas como masterdata, necesitará su evento homólogo. Anotado como
decisión pendiente (sección 8).

### Tabla comando → agregado → evento

| Comando (azul) | Agregado (amarillo) | Evento de dominio (naranja) | ¿Sale al bus? |
|---|---|---|---|
| CrearProducto | Product | ProductoCreadoEnBorrador (interno) | No |
| EditarProducto (en BORRADOR) | Product | — | No |
| PublicarProducto | Product | **ProductCreated** | Sí |
| EditarProducto (en PUBLICADO) | Product | **ProductUpdated** | Sí |
| CambiarPrecio | Product | **PriceChanged** (evento distinto de ProductUpdated, a propósito) | Sí (solo si PUBLICADO) |
| DescatalogarProducto | Product | **ProductDiscontinued** | Sí |

**Decisión de análisis — semántica de `ProductCreated`:** el evento se publica en la
**primera publicación**, no en el alta del borrador. Razón de negocio: para los
consumidores (order-ms, web), "existe un producto" significa "hay algo comprable". Los
borradores son trabajo en curso del equipo de contenido; externalizarlos obligaría a todos
los consumidores a filtrar por estado y llenaría el bus de ruido editorial. El contrato del
evento conserva el nombre `ProductCreated` fijado en architecture.md; si arch21 prefiere
renombrarlo a `ProductPublished` por precisión semántica, es cambio de contrato barato
ahora (no hay consumidores aún) — anotado en pendientes.

**Decisión de análisis — `PriceChanged` es de primera clase, no un `ProductUpdated` más:**
el precio tiene consumidores con necesidades distintas a la ficha (order-ms valida importes;
en el futuro, notificaciones de bajada de precio, repricing de campaña). Mezclarlo en
`ProductUpdated` obligaría a los consumidores a hacer diff de snapshots para detectar si
cambió el precio. Comando propio, evento propio, historial propio.

### Read models (verde)

| Read model | Consumidor | Fuente |
|---|---|---|
| Listado CMS (todos los estados, filtros por estado/categoría/texto) | CMS :5175 | product-ms (REST vía gateway) |
| Ficha + listado web pública (solo PUBLICADO) | web :5174 | product-ms (REST vía gateway) |
| Réplica producto/precio | order-ms | eventos ProductCreated/Updated/PriceChanged/Discontinued |
| Réplicas masterdata | product-ms | eventos de catalog-ms (siembra por migración mientras no existan) |

---

## 3. Casos de uso (lenguaje de negocio)

### Imprescindibles fase 1

El criterio de hecho de la fase 1 es "alta de producto desde CMS visible en web, pasando
por el gateway": estos siete casos de uso son el mínimo que lo cumple.

| # | Caso de uso | Actor | Resumen |
|---|---|---|---|
| UC-01 | Crear producto (borrador) | Gestor de catálogo (CMS) | Alta de ficha en estado BORRADOR |
| UC-02 | Editar producto | Gestor de catálogo | Modificar ficha (no el precio) en BORRADOR o PUBLICADO |
| UC-03 | Publicar producto | Gestor de catálogo | BORRADOR → PUBLICADO; primer momento en que el producto existe para el resto del sistema |
| UC-04 | Cambiar precio | Gestor de catálogo | Nuevo precio vigente, con motivo; genera historial |
| UC-05 | Descatalogar producto | Gestor de catálogo | PUBLICADO → DESCATALOGADO (terminal) |
| UC-06 | Consultar / listar productos (CMS) | Gestor de catálogo | Todos los estados, paginado, filtros básicos |
| UC-07 | Consultar / listar productos publicados (web) | Visitante / cliente | Solo PUBLICADO; ficha completa + listado paginado |

### Detalle de los casos de uso críticos

```
CASO DE USO UC-01: Crear producto (borrador)
  Actor: Gestor de catálogo (rol CMS autenticado)
  Precondición: gestor autenticado con rol de gestión de catálogo
  Flujo principal:
    1. El gestor introduce SKU, nombre, tipo (físico/digital), descripción,
       categoría, marca, tipo de IVA y precio inicial propuesto
    2. El sistema verifica que el SKU no existe ya (identidad comercial única)
    3. El sistema verifica las referencias de masterdata contra su réplica local
    4. El sistema registra el producto en estado BORRADOR
  Flujos alternativos:
    2a. SKU duplicado → rechazar con mensaje de negocio
    3a. Referencia de masterdata desconocida en la réplica → se ADMITE en borrador
        con aviso (la réplica puede ir por detrás); ver invariante I-6
  Postcondición: producto en BORRADOR, invisible fuera de product-ms
  Evento externo: ninguno (decisión de análisis, sección 2)
```

```
CASO DE USO UC-03: Publicar producto
  Actor: Gestor de catálogo
  Precondición: producto en BORRADOR
  Flujo principal:
    1. El gestor solicita la publicación
    2. El sistema valida la completitud comercial: nombre, descripción, imagen
       principal, precio > 0, categoría/marca/IVA existentes en la réplica
    3. Si es digital: valida que existe referencia de artefacto de entrega
    4. El sistema pasa el producto a PUBLICADO
  Flujos alternativos:
    2a-3a. Falta cualquier requisito → rechazo con la lista de carencias;
           el producto sigue en BORRADOR
  Postcondición: producto visible en web y replicable por order-ms
  Evento generado: ProductCreated (snapshot completo de ficha + precio)
```

```
CASO DE USO UC-04: Cambiar precio
  Actor: Gestor de catálogo
  Precondición: producto en BORRADOR o PUBLICADO (no en DESCATALOGADO)
  Flujo principal:
    1. El gestor introduce el nuevo precio y un motivo (campaña, corrección,
       repricing…)
    2. El sistema valida precio > 0 y moneda soportada
    3. El sistema cierra la vigencia del precio anterior y abre la del nuevo
       (historial completo de precios: quién, cuándo, por qué)
  Postcondición: nuevo precio vigente; historial ampliado
  Evento generado: PriceChanged — SOLO si el producto está PUBLICADO
    (un cambio de precio en borrador es edición interna, no noticia)
  Nota de negocio: order-ms NUNCA usa este evento para repreciar pedidos
    existentes — el precio de línea de pedido es snapshot (driver del monorepo)
```

```
CASO DE USO UC-05: Descatalogar producto
  Actor: Gestor de catálogo
  Precondición: producto en PUBLICADO
  Flujo principal:
    1. El gestor solicita la descatalogación indicando motivo (opcional)
    2. El sistema pasa el producto a DESCATALOGADO (estado terminal)
  Postcondición: el producto deja de ser comprable; su ficha se conserva
    (los pedidos históricos y sus snapshots siguen teniendo sentido de negocio)
  Evento generado: ProductDiscontinued
  Decisión de negocio: DESCATALOGADO es terminal en fase 1. "Volver a vender
    el mismo producto" = crear producto nuevo (el SKU antiguo queda reservado
    por trazabilidad, no se libera). La retirada TEMPORAL de venta (pausar)
    se aplaza — ver "pueden esperar".
```

### Pueden esperar (explícitamente fuera de fase 1)

| Caso de uso | Por qué puede esperar | Fase sugerida |
|---|---|---|
| Pausar/reanudar venta (estado SUSPENDIDO) | La fase 1 no tiene aún compra; descatalogar cubre el 90 % de la necesidad editorial | 2–3 |
| Precios programados con vigencia futura (campañas BF) | Requiere scheduler/vigencias; el driver de campaña es de escala de lectura, no de programación de precios | 4 |
| Variantes (talla/color) | Cambia la forma del agregado; meterlo "por si acaso" en fase 1 es sobrediseño sin caso de uso web | 4 |
| Galería multi-imagen | Fase 1: una imagen principal (URL) basta para el criterio de hecho | 2–3 |
| Búsqueda facetada / texto completo | El listado paginado con filtros simples cubre fase 1 | 4 |
| Import/export masivo de catálogo | Herramienta de productividad, no de negocio mínimo | 4 |

---

## 4. Agregados e invariantes

```
CONTEXTO: Producto
│
└── AGGREGATE ROOT: Product
    ├── Identidad: ProductId (UUID) — identidad técnica
    │              Sku — identidad comercial, única e inmutable tras el alta
    ├── Value Objects:
    │   ├── Money (importe, moneda) — precio de venta vigente
    │   ├── ProductType (FISICO | DIGITAL) — inmutable tras el alta
    │   ├── ProductStatus (BORRADOR | PUBLICADO | DESCATALOGADO)
    │   ├── MasterdataRefs (categoríaId, marcaId, tipoIvaId) — ids externos
    │   └── DigitalAssetRef (solo si DIGITAL) — referencia del artefacto de entrega
    ├── Historial de precios: lista de vigencias (importe, desde, hasta, motivo, autor)
    │   — vive dentro de la frontera del agregado; nadie lo modifica desde fuera
    └── Eventos: ProductCreated, ProductUpdated, PriceChanged, ProductDiscontinued
```

**Un solo agregado.** El precio no es agregado propio: cambia siempre junto con la
identidad del producto, sus invariantes son invariantes del producto (un producto publicado
siempre tiene exactamente un precio vigente) y no hay contención de escritura que justifique
separarlo (el precio lo cambia un gestor, no miles de transacciones concurrentes). Las
réplicas de masterdata **no son agregados**: son datos de lectura de otro contexto.

### Invariantes de negocio

| # | Invariante | Alcance |
|---|---|---|
| I-1 | El precio vigente es siempre > 0 y en moneda soportada. [ASUNCIÓN] Fase 1: solo EUR; el modelo lleva moneda explícita para no cerrar la puerta | Siempre |
| I-2 | El SKU es único en todo el catálogo e inmutable tras el alta | Siempre |
| I-3 | Transiciones de estado válidas: BORRADOR→PUBLICADO, PUBLICADO→DESCATALOGADO. DESCATALOGADO es terminal: no se edita, no se repone, no cambia de precio | Siempre |
| I-4 | Un producto PUBLICADO está comercialmente completo: nombre, descripción, imagen principal, precio vigente, categoría/marca/IVA resueltas | Al publicar y en toda edición posterior |
| I-5 | Un producto DIGITAL debe tener referencia de artefacto de entrega antes de publicarse; un FISICO no la tiene. El tipo es inmutable (cambiar la naturaleza = producto nuevo) | Al publicar |
| I-6 | Las referencias de masterdata deben existir en la réplica local **para publicar** (validación estricta); en BORRADOR se admiten con aviso (la réplica puede ir por detrás del masterdata real) | Al publicar |
| I-7 | En todo momento hay como máximo un precio vigente; el historial no tiene huecos ni solapes desde la publicación | Siempre |

### Físico vs digital — consecuencias de negocio

| | FISICO | DIGITAL |
|---|---|---|
| Stock | Lo gestiona order-ms (reservas, TTL) | Sin stock: disponibilidad infinita (order-ms no reserva) |
| Entrega | Envío a dirección (fase 2+, order-ms) | notification-ms entrega tras OrderPaid usando la referencia de artefacto |
| Datos propios | Peso/dimensiones — **aplazado** a fase 2 (los necesita el transportista, fase 4; no el criterio de hecho de fase 1) | DigitalAssetRef obligatoria para publicar |
| En el evento | `tipo=FISICO` — order-ms decide reservar | `tipo=DIGITAL` — order-ms omite reserva; notification lee la referencia |

---

## 5. Eventos publicados (contrato conceptual)

Todos con **snapshot completo de negocio** (event-carried state transfer: el consumidor no
debe volver a preguntar), envelope común (identificador de evento, tipo, **versión de
esquema**, fecha de ocurrencia, id de agregado) y publicación vía **Outbox** en la misma
transacción que el cambio de estado — requisitos duros de design-drivers.md, no opciones.

| Evento | Disparador de negocio | Payload conceptual (campos de negocio) | Consumidores |
|---|---|---|---|
| **ProductCreated** | Primera publicación del producto (UC-03) | Snapshot completo: productId, sku, nombre, descripción, tipo (físico/digital), categoríaId, marcaId, tipoIvaId, precio vigente (importe, moneda), imagen principal, referencia de artefacto digital (si aplica), fecha de publicación | order-ms (crea réplica local de producto comprable) |
| **ProductUpdated** | Edición de ficha de un producto PUBLICADO (UC-02) | Mismo snapshot completo que ProductCreated (el consumidor reemplaza, no parchea) | order-ms (refresca réplica) |
| **PriceChanged** | Cambio de precio de un producto PUBLICADO (UC-04) | productId, sku, precio anterior (importe, moneda), precio nuevo (importe, moneda), motivo, fecha de efecto | order-ms (actualiza precio de réplica — jamás repricea pedidos); futuro: notification-ms (avisos de bajada de precio) |
| **ProductDiscontinued** | Descatalogación (UC-05) | productId, sku, motivo (opcional), fecha | order-ms (marca la réplica como no comprable; el carrito que lo contenga debe reaccionar — caso de order-ms, no nuestro); futuro: notification-ms |

Reglas de negocio del contrato:

- **El orden por producto importa** (Updated después de Created, Discontinued el último):
  el contrato debe garantizar orden por agregado. Cómo (clave de partición, etc.) es de arch21.
- Los consumidores son **idempotentes** (driver): reemitir un evento no puede duplicar réplicas.
- Los eventos **no llevan datos de masterdata expandidos** (nombre de categoría, % de IVA):
  solo ids. Quien necesite el detalle mantiene su propia réplica del masterdata — evita que
  product-ms se convierta en repetidor de catalog-ms y que un cambio de IVA exija reemitir
  todo el catálogo.

---

## 6. Referencias a masterdata (catalog-ms)

Driver obligatorio: **masterdata nunca en camino crítico** — ni en la compra ni tampoco,
por decisión de este análisis, en el camino de escritura del CMS (una llamada síncrona a
catalog-ms para validar una categoría al guardar reintroduciría el acoplamiento en runtime
que el driver quiere matar).

Mecánica:

1. product-ms guarda **solo el id** de categoría, marca y tipo de IVA en la ficha.
2. Mantiene **tablas de réplica local** (`md_categoria`, `md_marca`, `md_tipo_iva`) con los
   campos mínimos para validar y mostrar (id, nombre, estado activo; el tipo de IVA además
   el porcentaje para poder desglosar).
3. La réplica se alimenta de los eventos de catalog-ms (`CategoryChanged`,
   `TaxRateChanged`, `BrandChanged` propuesto), con consumidor idempotente y DLQ.
4. **Arranque en frío** (los eventos de catalog-ms aún no existen): la réplica se **siembra
   por migración de datos** con el masterdata acordado. Cuando catalog-ms publique, el
   consumidor toma el relevo sin cambiar el modelo.
5. Validación en dos niveles (invariante I-6): **blanda en borrador** (se admite id
   desconocido con aviso — la réplica es eventualmente consistente), **estricta al
   publicar** (no se publica un producto con categoría/marca/IVA que la réplica no conozca).
6. Si catalog-ms desactiva una categoría con productos publicados, los productos **no** se
   despublican automáticamente — [ASUNCIÓN] decisión de negocio pendiente; por defecto se
   señaliza en el CMS y decide un humano.

---

## 7. Propuesta de esquema lógico — `productdb`

Database-per-service: ningún otro micro toca `productdb`. Los `*_id` hacia masterdata son
**referencias lógicas sin FK real** (el masterdata vive en `catalogdb`); dentro de
`productdb` sí hay FKs reales entre tablas propias.

```
SERVICIO: product-ms → BD: productdb

  product
    id (UUID, PK) · sku (único, inmutable) · nombre · descripcion
    tipo (FISICO|DIGITAL) · estado (BORRADOR|PUBLICADO|DESCATALOGADO)
    categoria_id* · marca_id* · tipo_iva_id*        ← referencias lógicas a masterdata
    imagen_principal_url · digital_asset_ref (nullable, obligatorio si DIGITAL al publicar)
    precio_vigente_importe · precio_vigente_moneda  ← desnormalizado para lectura
    publicado_en (nullable) · descatalogado_en (nullable) · motivo_descatalogacion
    version (optimistic locking) · created_at · updated_at

  product_price_history                             ← historial dentro del agregado
    id (PK) · product_id (FK → product) · importe · moneda
    vigente_desde · vigente_hasta (nullable = vigente ahora)
    motivo · cambiado_por (userId del gestor) · created_at
    — I-7: sin solapes ni huecos por producto

  md_categoria / md_marca / md_tipo_iva             ← réplicas de masterdata (solo lectura
    id (PK, el id de catalog-ms) · nombre · activo     de negocio; escribe el consumidor
    [md_tipo_iva: + porcentaje] · actualizado_en       de eventos o la migración semilla)

  outbox                                            ← patrón Outbox (driver obligatorio)
    id (PK) · aggregate_type ('Product') · aggregate_id
    event_type · event_schema_version · payload · created_at · published_at (nullable)
    — se escribe en LA MISMA transacción que el cambio en product;
      un relay la publica al bus y marca published_at

  processed_events                                  ← idempotencia como consumidor
    event_id (PK) · event_type · processed_at          (eventos de catalog-ms)
```

Notas de análisis (el DDL fino es de arch21/implementación):

- `precio_vigente_*` en `product` es desnormalización deliberada: la lectura de ficha/listado
  (el 99 % del tráfico web) no debe joinear con el historial. La fuente de la verdad temporal
  es `product_price_history`; la coherencia entre ambas es invariante del agregado (I-7).
- El historial de precios está en BD además de en los eventos: el negocio necesita
  consultarlo (auditoría, "¿cuánto costaba en campaña?") sin releer el bus.
- No hay tabla de imágenes ni de variantes: fuera de fase 1 (sección 3).

---

## 8. Entrega para arch21

**Bounded context:** Producto — fuente de verdad de ficha comercial y precio. Frontera
verificada: catalog-ms hoy solo tiene referencia geográfica; su masterdata comercial
(categorías/IVA/marcas) es trabajo nuevo, no hay solape ni migración.

**Aggregates:** uno — `Product` (root), con historial de precios dentro de la frontera.
Las réplicas de masterdata son read models, no agregados.

**Casos de uso fase 1:** 7 imprescindibles (UC-01…UC-07: alta borrador, edición,
publicación, cambio de precio, descatalogación, listado CMS, consulta pública). 6 aplazados
con fase sugerida (pausar venta, precios programados, variantes, galería, búsqueda
facetada, import masivo).

**Eventos publicados:** `ProductCreated` (en la publicación, no en el alta),
`ProductUpdated`, `PriceChanged` (primera clase, solo en PUBLICADO), `ProductDiscontinued`.
Snapshot completo, Outbox, orden garantizado por producto, sin masterdata expandido.

**Eventos consumidos:** `CategoryChanged`, `TaxRateChanged`, (`BrandChanged` propuesto) de
catalog-ms — réplica local sembrada por migración hasta que existan.

**Esquema lógico:** 7 tablas (`product`, `product_price_history`, 3 réplicas masterdata,
`outbox`, `processed_events`).

**Decisiones pendientes para arch21 (criterio arquitectónico, no de negocio):**

1. Multi-módulo vs single module: el dominio tiene ciclo de vida e invariantes reales pero
   solo 7 casos de uso — caso frontera del árbol de decisión (skill `decision-tree`).
2. ¿Renombrar el contrato `ProductCreated` → `ProductPublished`? Semánticamente más preciso;
   coste cero hoy (sin consumidores), pero toca el nombre fijado en architecture.md.
3. Formato y versionado del esquema de eventos (JSON Schema vs Avro/Registry) y diseño de
   topics/particionado que garantice orden por producto.
4. Contract testing productor↔consumidor: mecanismo concreto (el driver exige que exista).
5. Endpoint público de lectura: ¿mismo API REST con visibilidad por rol, o contrato
   separado CMS vs web pública? (API-first: decidir antes del `openapi.yaml`).

**Decisiones de negocio pendientes (para el product owner, no para arch21):**

- Qué hacer con productos publicados cuando su categoría/marca se desactiva en masterdata
  (propuesta por defecto: señalizar en CMS, decide un humano).
- Confirmar EUR como única moneda de fase 1 y el precio como PVP con IVA incluido
  ([ASUNCIÓN] sección 9).

## 9. Registro de asunciones

| # | Asunción | Impacto si cambia |
|---|---|---|
| A-1 | Moneda única EUR en fase 1; el modelo lleva moneda explícita — **✅ CONFIRMADA por el PO (2026-07-07): solo EUR de momento** | Bajo: el VO Money ya la contempla |
| A-2 | El precio del producto es **PVP con IVA incluido** (B2C: es lo que fija marketing y ve el cliente); el `tipo_iva_id` sirve para el desglose en factura/pedido — **✅ CONFIRMADA por el PO (2026-07-07)** | Medio: si fuera base imponible, cambia el payload de PriceChanged y el cálculo en order-ms |
| A-3 | Los eventos de masterdata de catalog-ms no existen al arrancar; siembra por migración | Nulo en el modelo: solo cambia la carga inicial |
| A-4 | `BrandChanged` se añadirá al contrato de catalog-ms (architecture.md solo lista Category/TaxRate) | Bajo: réplica de marcas sembrada a mano mientras tanto |
| A-5 | Peso/dimensiones del producto físico se aplazan a fase 2+ (los pide el transportista, fase 4) | Bajo: columnas nuevas + evento versionado |
| A-6 | DESCATALOGADO terminal y SKU reservado para siempre (trazabilidad de pedidos históricos) | Medio: reabrir exigiría nuevo estado y regla de reactivación |
