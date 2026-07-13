# Backoffice de pedidos + gestión de stock en CMS — Plan de implementación

> **For agentic workers:** ejecutar con checkpoints por tarea (executing-plans). Los pasos
> usan checkboxes `- [ ]` para seguimiento. Rama: `claude/fase4`. **NO tocar los ficheros
> sin trackear de `arqui-billing-ms/` ni `docker/postgres/init/01-create-databases.sql`
> (pertenecen a otro frente de trabajo).**

**Goal:** que un gestor pueda, desde el CMS, (1) listar todos los pedidos, ver su detalle y
ejecutar las transiciones `PAID → SHIPPED → DELIVERED`, y (2) consultar existencias y
registrar entradas de mercancía — cerrando el ciclo de vida del pedido que hoy es
inalcanzable (el dominio ya modela `markShipped`/`markDelivered` pero nada los invoca).

**Architecture:** endpoints admin nuevos en order-ms bajo `/api/admin/orders/**`
(ROLE_ADMIN) + `GET /api/stock` batch (ya cae bajo `/api/stock/**` → ADMIN). Sin pantalla
de "Pagos": los intentos de pago se muestran en el detalle del pedido (pagos es módulo
interno, no micro — decisión 2026-07). El CMS habla con order-ms vía gateway, igual que
la feature de cupones. **Cero cambios en el módulo `domain`** (las transiciones ya están
modeladas; territorio arch21).

**Tech Stack:** order-ms = Java 25 · Boot 4.1 · Spring Data JDBC · OpenAPI codegen
(interfaces por tag) · IT con Testcontainers invocando use cases. CMS = React 19 ·
TanStack Router/Query · shadcn/ui · cliente axios en `packages/shared`.

---

## Decisiones de diseño (cerradas antes de codificar)

1. **Reutilizar `OrderResponse`/`OrderSummary`/`OrderPageResponse`** para las superficies
   admin, añadiendo `userId` opcional (siempre poblado — es el dueño; para el cliente es
   su propio id, no filtra nada). Evita un árbol paralelo de DTOs `AdminOrderXxx` y un
   segundo mapper: a esta escala la duplicación costaría más que la separación.
2. **Paginación en BD, no en memoria** (a diferencia de `listMyOrders`, que pagina la lista
   de un solo usuario): el listado cross-usuario crece sin límite. Derived queries de
   Spring Data JDBC con `Pageable` (los `@Query` a mano no hidratan `@MappedCollection`).
3. **Filtro por estado como token `String`** en el port (el enum REST `OrderStatus`
   restringe los valores en el edge; la columna `status` ya almacena esos tokens).
4. **`GET /api/stock?productIds=a,b,c` batch** (1..100 ids): la tabla de productos del CMS
   necesita el stock de la página entera sin N peticiones. Devuelve solo los productos con
   ficha de stock; digitales/borradores se omiten y el CMS pinta "—". Lectura SIN lock
   (`findAllById`), el lock pesimista queda para el checkout.
5. **Transiciones como acción-recurso** (`POST .../ship`, `.../deliver`), no `PATCH` de
   estado — mismo criterio que `coupons/{code}/deactivate`: solo hay dos mutaciones legales.
6. **Errores:** reutilizar el mapeo existente — `404 ORDER_NOT_FOUND`,
   `409 INVALID_STATE_TRANSITION` (de `InvalidOrderStateException`, ya cableado en
   `RestExceptionHandler`). Cero handlers nuevos.
7. **Sin evento `OrderShipped`/`OrderDelivered`**: nadie los consume hoy (YAGNI). Cuando
   llegue el ítem "transportista" de fase 4 se decidirá con su diseño. Ship/deliver sí van
   en transacción (save con `@Version`) y con log de hito de negocio.

## Mapa de ficheros

**order-ms (backend):**

| Acción | Fichero |
|---|---|
| Modificar | `arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-api/src/main/resources/openapi/openapi.yaml` — tag `admin-orders`, 4 paths admin + `GET /api/stock`, `userId` en OrderResponse/OrderSummary |
| Modificar | `arqui-order-ms-application/.../port/out/persistence/OrderRepository.java` — `findPageByStatus`, `countByStatus` |
| Modificar | `arqui-order-ms-application/.../port/out/persistence/StockItemRepository.java` — `findByIds` (sin lock) |
| Crear | `arqui-order-ms-application/.../port/in/order/ListOrdersAdminUseCase.java` (con record `OrdersPage`) |
| Crear | `arqui-order-ms-application/.../port/in/order/GetOrderAdminUseCase.java` |
| Crear | `arqui-order-ms-application/.../port/in/order/ShipOrderUseCase.java` |
| Crear | `arqui-order-ms-application/.../port/in/order/DeliverOrderUseCase.java` |
| Crear | `arqui-order-ms-application/.../port/in/stock/GetStockLevelsUseCase.java` |
| Crear | `arqui-order-ms-application/.../application/order/usecase/{ListOrdersAdmin,GetOrderAdmin,ShipOrder,DeliverOrder}UseCaseImpl.java` |
| Crear | `arqui-order-ms-application/.../application/stock/usecase/GetStockLevelsUseCaseImpl.java` |
| Modificar | `arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-persistence/.../repository/SpringDataOrderRepository.java` — extender `PagingAndSortingRepository`, `findByStatus(String, Pageable)` |
| Modificar | `.../persistence/adapter/JdbcOrderRepository.java` y `.../adapter/JdbcStockItemRepository.java` — métodos nuevos del port |
| Crear | `arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-rest/.../controller/AdminOrdersController.java` |
| Modificar | `.../rest/controller/StockController.java` — `listStockLevels` |
| Modificar | `.../rest/mapper/OrderRestMapper.java` — poblar `userId` |
| Modificar | `arqui-order-ms-boot/.../config/SecurityConfig.java` — `/api/admin/**` → ADMIN |
| Modificar | `arqui-order-ms-boot/.../config/BeanConfiguration.java` — 5 beans nuevos |
| Test | `arqui-order-ms-boot/src/test/java/com/arqui/order/boot/it/AdminBackofficeIT.java` |

**Gateway:** modificar `arqui-gateway/src/main/resources/application.yml` — añadir
`/api/admin/**` al Path de la ruta de order-ms.

**Frontend (arqui-web):**

| Acción | Fichero |
|---|---|
| Modificar | `packages/shared/src/types/order.types.ts` — `userId?` en OrderSummary/OrderResponse, `StockLevel`, `GetAdminOrdersParams`, `ReceiveStockRequest` |
| Crear | `packages/shared/src/api/admin-orders.api.ts` y `packages/shared/src/api/stock.api.ts` |
| Modificar | `packages/shared/src/index.ts` — exports nuevos |
| Crear | `apps/cms/src/features/orders/hooks/useAdminOrders.ts` |
| Crear | `apps/cms/src/features/orders/components/order-status-badge.tsx`, `order-table.tsx` |
| Crear | `apps/cms/src/routes/_authenticated/orders/index.tsx` y `orders/$orderId.tsx` |
| Crear | `apps/cms/src/features/stock/hooks/useStock.ts`, `apps/cms/src/features/stock/components/stock-receive-dialog.tsx` |
| Modificar | `apps/cms/src/features/products/components/product-table.tsx` — columna Stock + acción "Recibir" |
| Modificar | `apps/cms/src/routes/_authenticated/products/index.tsx` — cablear stock levels |
| Modificar | `apps/cms/src/components/layout/cms-sidebar.tsx` — ítem "Pedidos" |

**Docs:** `docs/architecture.md` (línea de routing del gateway + tabla síncrona),
`arqui-order-ms/AGENTS.md` (superficies de seguridad si procede).

---

## Chunk 1: contrato + backend order-ms

### Task 1: Contrato OpenAPI

**Files:** Modify `arqui-order-ms-infrastructure-api/src/main/resources/openapi/openapi.yaml`

- [ ] **1.1** Añadir tag `admin-orders` ("Backoffice de pedidos — requiere rol de administración") a la lista `tags`.
- [ ] **1.2** Añadir a la sección de seguridad del `info.description`: `/api/admin/**` → ROLE_ADMIN.
- [ ] **1.3** Añadir paths (después de `/api/orders/{id}/payments`):

```yaml
  /api/admin/orders:
    get:
      tags: [admin-orders]
      summary: Listar pedidos de la tienda (backoffice)
      description: |
        Listado cross-usuario para el gestor, más recientes primero, con filtro opcional
        por estado. Paginación en BD. A diferencia de /api/orders, cada resumen incluye
        el userId del dueño.
      operationId: listOrdersAdmin
      x-required-roles: [ROLE_ADMIN]
      parameters:
        - name: status
          in: query
          required: false
          schema: { $ref: '#/components/schemas/OrderStatus' }
        - name: page
          in: query
          schema: { type: integer, minimum: 0, default: 0 }
        - name: size
          in: query
          schema: { type: integer, minimum: 1, maximum: 100, default: 20 }
      responses:
        '200':
          description: Página de pedidos de la tienda
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrderPageResponse' }
        '401': { $ref: '#/components/responses/Unauthorized' }
        '403': { $ref: '#/components/responses/Forbidden' }

  /api/admin/orders/{id}:
    get:
      tags: [admin-orders]
      summary: Detalle de un pedido (backoffice, cualquier usuario)
      operationId: getOrderAdmin
      x-required-roles: [ROLE_ADMIN]
      parameters:
        - name: id
          in: path
          required: true
          schema: { type: string, format: uuid }
      responses:
        '200':
          description: Pedido
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrderResponse' }
        '401': { $ref: '#/components/responses/Unauthorized' }
        '403': { $ref: '#/components/responses/Forbidden' }
        '404':
          description: No existe
          content:
            application/json:
              schema: { $ref: '#/components/schemas/ErrorResponse' }

  /api/admin/orders/{id}/ship:
    post:
      tags: [admin-orders]
      summary: Marcar enviado (PAID → SHIPPED)
      description: |
        Transición de gestor sobre pedidos con líneas físicas. Acción-recurso y no PATCH
        a propósito (mismo criterio que coupons/deactivate). Sobre un estado distinto de
        PAID responde 409 (un 100 % digital nunca pasa por aquí: entrega directa al pagar).
      operationId: shipOrder
      x-required-roles: [ROLE_ADMIN]
      parameters:
        - name: id
          in: path
          required: true
          schema: { type: string, format: uuid }
      responses:
        '200':
          description: Pedido en SHIPPED
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrderResponse' }
        '401': { $ref: '#/components/responses/Unauthorized' }
        '403': { $ref: '#/components/responses/Forbidden' }
        '404':
          description: No existe
          content:
            application/json:
              schema: { $ref: '#/components/schemas/ErrorResponse' }
        '409':
          description: El pedido no está en PAID (`code = INVALID_STATE_TRANSITION`)
          content:
            application/json:
              schema: { $ref: '#/components/schemas/ErrorResponse' }

  /api/admin/orders/{id}/deliver:
    post:
      tags: [admin-orders]
      summary: Marcar entregado (SHIPPED → DELIVERED)
      operationId: deliverOrder
      x-required-roles: [ROLE_ADMIN]
      parameters:
        - name: id
          in: path
          required: true
          schema: { type: string, format: uuid }
      responses:
        '200':
          description: Pedido en DELIVERED
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrderResponse' }
        '401': { $ref: '#/components/responses/Unauthorized' }
        '403': { $ref: '#/components/responses/Forbidden' }
        '404':
          description: No existe
          content:
            application/json:
              schema: { $ref: '#/components/schemas/ErrorResponse' }
        '409':
          description: El pedido no está en SHIPPED (`code = INVALID_STATE_TRANSITION`)
          content:
            application/json:
              schema: { $ref: '#/components/schemas/ErrorResponse' }
```

- [ ] **1.4** Añadir bajo `/api/stock` (path nuevo, hermano de `/api/stock/{productId}/receipts`):

```yaml
  /api/stock:
    get:
      tags: [stock]
      summary: Consultar existencias de un lote de productos
      description: |
        Lectura batch para el CMS (la tabla de productos pide su página entera de una vez).
        Devuelve SOLO los productos con ficha de stock: digitales e ids desconocidos se
        omiten en silencio — el front pinta "—". Sin lock: la protección pesimista de I-7
        es del checkout, no de una consulta.
      operationId: listStockLevels
      x-required-roles: [ROLE_ADMIN]
      parameters:
        - name: productIds
          in: query
          required: true
          style: form
          explode: false
          schema:
            type: array
            minItems: 1
            maxItems: 100
            items: { type: string, format: uuid }
      responses:
        '200':
          description: Existencias de los productos encontrados
          content:
            application/json:
              schema:
                type: array
                items: { $ref: '#/components/schemas/StockResponse' }
        '400': { $ref: '#/components/responses/BadRequest' }
        '401': { $ref: '#/components/responses/Unauthorized' }
        '403': { $ref: '#/components/responses/Forbidden' }
```

- [ ] **1.5** Añadir `userId` (opcional, siempre poblado) a `OrderResponse` y `OrderSummary`:

```yaml
        userId:
          type: string
          format: uuid
          description: Dueño del pedido. Siempre viaja; imprescindible en las superficies admin.
```

- [ ] **1.6** Regenerar y verificar: `cd arqui-order-ms && ../mvnw -q -pl arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-api install` (o `mvn`). Esperado: BUILD SUCCESS y `AdminOrdersApi.java` en `target/generated-sources` con los 4 métodos; `StockApi` con `listStockLevels(List<UUID>)`.
- [ ] **1.7** Commit: `fase4-backoffice: contrato — superficies admin de pedidos y consulta batch de stock`

### Task 2: Application — ports y casos de uso

**Files:** ver mapa. Sin Spring, sin Lombok; logging de hitos con slf4j como los use cases instrumentados (commit 0e4e425).

- [ ] **2.1** `OrderRepository` — añadir:

```java
    /** Backoffice: página cross-usuario, más recientes primero. statusToken null = todos. */
    List<Order> findPageByStatus(String statusToken, int page, int size);

    /** Backoffice: total para la paginación. statusToken null = todos. */
    long countByStatus(String statusToken);
```

- [ ] **2.2** `StockItemRepository` — añadir:

```java
    /**
     * Lectura batch SIN lock (consulta del CMS): el lock pesimista (findByIdsLocking)
     * queda para las escrituras del checkout. Ids desconocidos se omiten.
     */
    List<StockItem> findByIds(Collection<UUID> productIds);
```

- [ ] **2.3** Ports in nuevos (paquete `port.in.order` / `port.in.stock`):

```java
/** Backoffice: listado cross-usuario con filtro opcional por estado (fase 4). */
public interface ListOrdersAdminUseCase {
    OrdersPage execute(String statusToken, int page, int size);

    /** Página de dominio: application no conoce Pageable de Spring. */
    record OrdersPage(List<Order> content, int page, int size, long totalElements) {}
}

/** Backoffice: detalle sin comprobación de dueño (el rol ADMIN ya pasó el edge). */
public interface GetOrderAdminUseCase {
    Order execute(OrderId orderId);
}

/** Backoffice: PAID → SHIPPED (transición modelada en fase 2, expuesta en fase 4). */
public interface ShipOrderUseCase {
    Order execute(OrderId orderId);
}

/** Backoffice: SHIPPED → DELIVERED. */
public interface DeliverOrderUseCase {
    Order execute(OrderId orderId);
}

/** Backoffice: existencias de un lote de productos (solo los que tienen ficha). */
public interface GetStockLevelsUseCase {
    List<StockItem> execute(Collection<UUID> productIds);
}
```

- [ ] **2.4** Impls en `application/order/usecase/` y `application/stock/usecase/`. Patrón
  Ship (Deliver idéntico con `markDelivered`):

```java
public class ShipOrderUseCaseImpl implements ShipOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(ShipOrderUseCaseImpl.class);

    private final OrderRepository orderRepository;
    private final Clock clock;

    public ShipOrderUseCaseImpl(OrderRepository orderRepository, Clock clock) {
        this.orderRepository = orderRepository;
        this.clock = clock;
    }

    @Override
    public Order execute(OrderId orderId) {
        var order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
        order.markShipped(clock.instant());
        var saved = orderRepository.save(order);
        log.info("Pedido enviado: orderId={}", orderId.value());
        return saved;
    }
}
```

  `ListOrdersAdminUseCaseImpl`: `findPageByStatus` + `countByStatus` → `OrdersPage`.
  `GetOrderAdminUseCaseImpl`: `findById().orElseThrow(OrderNotFoundException::new)`.
  `GetStockLevelsUseCaseImpl`: delega en `findByIds` (lista vacía → lista vacía, sin tocar BD).
  Firma exacta de `OrderNotFoundException`: copiar de `GetOrderUseCaseImpl`.
- [ ] **2.5** Compilar: `../mvnw -q -pl arqui-order-ms-application -am compile` (`-am` por el contrato). Esperado: BUILD SUCCESS.
- [ ] **2.6** Commit: `fase4-backoffice: application — listado/detalle admin, ship/deliver y stock batch`

### Task 3: Persistencia

- [ ] **3.1** `SpringDataOrderRepository`: extender también `PagingAndSortingRepository<OrderEntity, UUID>` y añadir `Page<OrderEntity> findByStatus(String status, Pageable pageable);` (derived query: hidrata las líneas, a diferencia de un `@Query` a mano).
- [ ] **3.2** `JdbcOrderRepository`:

```java
    @Override
    public List<Order> findPageByStatus(String statusToken, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        var entities = statusToken == null
                ? springDataRepository.findAll(pageable)
                : springDataRepository.findByStatus(statusToken, pageable);
        return entities.getContent().stream().map(OrderPersistenceMapper::toDomain).toList();
    }

    @Override
    public long countByStatus(String statusToken) {
        return statusToken == null
                ? springDataRepository.count()
                : springDataRepository.countByStatus(statusToken);
    }
```

  (añadir también `long countByStatus(String status);` al Spring Data repo).
- [ ] **3.3** `JdbcStockItemRepository.findByIds`: `springDataRepository.findAllById(productIds)` → map a dominio (mismo mapper que `findById`).
- [ ] **3.4** Compilar el módulo persistence. Esperado: BUILD SUCCESS.
- [ ] **3.5** Commit: `fase4-backoffice: persistencia — paginación cross-usuario y lectura batch de stock`

### Task 4: REST + seguridad + wiring

- [ ] **4.1** `OrderRestMapper`: en `toOrderResponse` y `toOrderSummary`, añadir `response.setUserId(order.userId());`.
- [ ] **4.2** `AdminOrdersController` (implementa `AdminOrdersApi` generado; mismo patrón que `OrdersController`, con `PaymentAttemptsReader` para el detalle):

```java
@RestController
public class AdminOrdersController implements AdminOrdersApi {
    // listOrdersAdmin: statusToken = status == null ? null : status.getValue()
    //   → ListOrdersAdminUseCase → OrderPageResponse (totalPages = ceil(total/size))
    // getOrderAdmin / shipOrder / deliverOrder → orderResponse(order) con attemptsReader
}
```

- [ ] **4.3** `StockController`: implementar `listStockLevels(List<UUID> productIds)` → `GetStockLevelsUseCase` → lista de `StockResponse`.
- [ ] **4.4** `SecurityConfig`: añadir **antes** de la línea de `/api/cart/**`:
  `.requestMatchers("/api/admin/**").hasRole("ADMIN")` y actualizar el javadoc de superficies.
- [ ] **4.5** `BeanConfiguration`: sección `// backoffice (fase 4)` — `listOrdersAdminUseCase`, `getOrderAdminUseCase`, `getStockLevelsUseCase` sin proxy (lecturas); `shipOrderUseCase`, `deliverOrderUseCase` con `transactional(...)`.
- [ ] **4.6** Build completo del micro: `../mvnw -q -pl '!arqui-order-ms-boot' install && ../mvnw -q -pl arqui-order-ms-boot compile` o directamente `../mvnw -q install -DskipTests` desde `arqui-order-ms/`. Esperado: BUILD SUCCESS.
- [ ] **4.7** Commit: `fase4-backoffice: REST admin + seguridad /api/admin/** + wiring`

### Task 5: IT de integración (Testcontainers)

**Files:** Create `arqui-order-ms-boot/src/test/java/com/arqui/order/boot/it/AdminBackofficeIT.java`

Patrón `CouponRedemptionIT`: use cases directos + `TestDataSeeder`. Helper local
`createPaidPhysicalOrder(userId)`: seed producto+stock+carrito → `checkoutUseCase` →
`handlePaymentOutcomeUseCase.execute(new PaymentOutcomeCommand(orderId, AUTHORIZED))`.

- [ ] **5.1** Tests:
  1. `shipThenDeliverHappyPath` — pedido físico PAID → ship → status SHIPPED → deliver → DELIVERED (releyendo de BD, no del retorno).
  2. `shipRejectsNonPaidOrder` — pedido en PENDING_PAYMENT → `assertThatThrownBy(... ship)` es `InvalidOrderStateException`.
  3. `shipRejectsDigitalDelivered` — pedido 100 % digital pagado (queda DELIVERED) → ship lanza `InvalidOrderStateException`.
  4. `listOrdersAdminFiltersByStatusAndPaginates` — sembrar ≥3 pedidos de usuarios distintos (2 PAID, 1 PENDING_PAYMENT); listar sin filtro (total ≥3, cross-usuario), con filtro PAID (solo PAID), y `size=1` (totalElements estable, content de 1, orden desc por fecha).
  5. `stockLevelsReturnsOnlyStockedProducts` — 2 físicos con stock (uno con reserva activa de un checkout: `available < onHand`) + 1 digital → la consulta de los 3 ids devuelve 2, con `available` descontando la reserva.
- [ ] **5.2** Ejecutar: `../mvnw -q -pl arqui-order-ms-boot test -Dtest=AdminBackofficeIT`. Esperado: 5 tests PASS.
- [ ] **5.3** Suite completa del micro: `../mvnw -q test` desde `arqui-order-ms/`. Esperado: todo verde (dominio + ITs existentes intactos).
- [ ] **5.4** Commit: `fase4-backoffice: IT — transiciones ship/deliver, listado admin y stock batch`

### Task 6: Gateway

- [ ] **6.1** `arqui-gateway/src/main/resources/application.yml`: añadir `/api/admin/**` al `Path` de la ruta de order-ms (y actualizar el comentario).
- [ ] **6.2** Compilar gateway. Commit: `fase4-backoffice: ruta /api/admin/** en el gateway hacia order-ms`

## Chunk 2: frontend CMS

### Task 7: shared — tipos y clientes API

- [ ] **7.1** `packages/shared/src/types/order.types.ts`: `userId?: string` en `OrderSummary` y `OrderResponse`; nuevos:

```ts
export interface GetAdminOrdersParams {
  status?: OrderStatus;
  page?: number;
  size?: number;
}

export interface StockLevel {
  productId: string;
  onHand: number;
  available: number;
}

export interface ReceiveStockRequest {
  quantity: number;
  reference: string;
}
```

- [ ] **7.2** `packages/shared/src/api/admin-orders.api.ts` (comentario: backoffice, ROLE_ADMIN, solo CMS):

```ts
export const adminOrdersApi = {
  getOrders(params?: GetAdminOrdersParams) → GET '/admin/orders'
  getOrder(id: string) → GET `/admin/orders/${id}`
  ship(id: string) → POST `/admin/orders/${id}/ship`
  deliver(id: string) → POST `/admin/orders/${id}/deliver`
};
```

- [ ] **7.3** `packages/shared/src/api/stock.api.ts`:

```ts
export const stockApi = {
  getLevels(productIds: string[]) → GET '/stock', params: { productIds: productIds.join(',') }
  receiveStock(productId: string, data: ReceiveStockRequest) → POST `/stock/${productId}/receipts`
};
```

- [ ] **7.4** Exportar ambos en `packages/shared/src/index.ts`.
- [ ] **7.5** Commit: `fase4-backoffice: shared — clientes adminOrders y stock`

### Task 8: CMS — pantalla Pedidos

Plantilla: feature `coupons` (hooks TanStack Query + tabla shadcn) y paginación de `products`.

- [ ] **8.1** `features/orders/hooks/useAdminOrders.ts`: `useAdminOrdersQuery(params)` (key `['admin-orders', params]`), `useAdminOrderQuery(id)`, `useShipOrder()` / `useDeliverOrder()` (invalidan `['admin-orders']`).
- [ ] **8.2** `features/orders/components/order-status-badge.tsx`: Badge por estado con etiqueta es (`PENDING_PAYMENT` → "Pendiente de pago", `PAID` → "Pagado", `SHIPPED` → "Enviado", `DELIVERED` → "Entregado", `EXPIRED` → "Expirado", `PAYMENT_FAILED` → "Pago fallido", `CANCELLED` → "Cancelado").
- [ ] **8.3** `features/orders/components/order-table.tsx`: columnas Pedido (id corto, mono), Cliente (userId corto, mono), Fecha, Estado (badge), Unidades, Total; fila → link al detalle; estados de carga/vacío como `CouponTable`.
- [ ] **8.4** `routes/_authenticated/orders/index.tsx`: filtro por estado (Select con "Todos"), tabla, paginación (patrón products). Título "Pedidos".
- [ ] **8.5** `routes/_authenticated/orders/$orderId.tsx`: detalle — cabecera (id, fecha, badge, userId), líneas (tabla: producto, tipo, cantidad, precio, total), totales (bruto/descuento si hay cupón, IVA desglosado, total), dirección de envío (u "Pedido 100 % digital"), intentos de pago (`paymentAttemptsUsed`/`Max`); acciones **Marcar enviado** (visible si `status === 'PAID' && !fullyDigital`) y **Marcar entregado** (si `SHIPPED`), ambas con `AlertDialog` de confirmación y toasts (éxito / 409 → "El pedido cambió de estado; recarga").
- [ ] **8.6** Sidebar: `{ title: 'Pedidos', to: '/orders', icon: ShoppingCart }` (lucide) entre Productos y Cupones.
- [ ] **8.7** Verificar en dev (`preview_start` cms): lista carga, filtro y detalle funcionan contra el stack local si está levantado; si no, al menos `npm run build` del workspace y lint (biome) verdes.
- [ ] **8.8** Commit: `fase4-backoffice: CMS — pantalla de pedidos con ship/deliver`

### Task 9: CMS — stock en la pantalla de productos

- [ ] **9.1** `features/stock/hooks/useStock.ts`: `useStockLevelsQuery(productIds)` (key `['stock', ids ordenados]`, `enabled: ids.length > 0`) devolviendo `Map<productId, StockLevel>`; `useReceiveStock()` (invalida `['stock']`).
- [ ] **9.2** `features/stock/components/stock-receive-dialog.tsx`: cantidad (entero ≥1) + referencia/albarán (obligatoria), submit → `receiveStock`; error 404 → toast "El producto no tiene ficha de stock (borrador o digital)".
- [ ] **9.3** `product-table.tsx`: columna **Stock** tras Precio — físico con ficha: `available / onHand` (`available` en rojo si 0); digital o sin ficha: "—". Acción "Recibir mercancía" (icono PackagePlus) solo en físicos. Los datos y el handler llegan por props desde la ruta.
- [ ] **9.4** `products/index.tsx`: derivar `productIds` físicos de la página → `useStockLevelsQuery`, pasar mapa + handler del diálogo a la tabla.
- [ ] **9.5** Verificación como 8.7. Commit: `fase4-backoffice: CMS — stock visible y entrada de mercancía en productos`

### Task 10: Docs + verificación final

- [ ] **10.1** `docs/architecture.md`: línea de routing del gateway (añadir `/api/admin`), tabla de comunicación síncrona (CMS → order-ms vía gateway: backoffice pedidos/stock).
- [ ] **10.2** `arqui-order-ms/AGENTS.md` y `docs/design.md`: mención breve de la superficie admin (una línea cada uno, sin duplicar el contrato).
- [ ] **10.3** Suite completa backend + build frontend. Si el stack local está levantado (docker compose + micros), verificación E2E por navegador: login CMS → Pedidos → ship/deliver de un pedido PAID → Productos → recibir mercancía y ver el stock actualizado.
- [ ] **10.4** Commit: `fase4-backoffice: docs — superficie admin en architecture y order-ms`

## Riesgos conocidos

- **`Page`/derived query con `Pageable` en Spring Data JDBC**: si `findByStatus(String, Pageable)` diera problemas con la colección anidada en la versión del proyecto, fallback: derived query `List<OrderEntity> findByStatus(String status, Pageable pageable)` + `countByStatus` (ya previsto). Nunca `@Query` a mano para el agregado (no hidrata líneas).
- **Codegen del tag `admin-orders`**: `useTags=true` debe producir `AdminOrdersApi`. Verificar el nombre real en `target/generated-sources` antes de escribir el controller.
- **`ProductSummary` del CMS debe exponer `type`**: si el listado de product-ms no lo trae, la columna Stock decide por presencia en la respuesta batch (sin ficha → "—") y la acción Recibir se muestra siempre que haya ficha.
