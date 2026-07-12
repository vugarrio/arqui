# Logging de Hitos de Negocio — Implementation Plan

> **Para agentes:** Plan autosuficiente — todas las decisiones están tomadas (ARCH-21,
> 2026-07-12); el ejecutor no decide criterio, solo aplica. Usar `@dev-backend-boot4` para
> los micros Boot 4 (order, product, notification, gateway). No toca user-ms ni catalog-ms
> (fuera de alcance de esta pasada). No requiere frontends.

**Goal:** Que una compra completa se pueda **narrar leyendo los logs**: hoy los niveles
están bien configurados pero los casos de uso de application no tienen ni un logger
(order-ms: ~15 llamadas, todas en infra; product-ms: 5; cero hitos de negocio). El síntoma
"apenas veo logs" no es de niveles, es de **ausencia de sentencias**.

**Criterio de hecho:** tras una compra E2E en local, `grep <traceId>` sobre los logs cuenta
la historia completa (pedido creado → cobro → PAID → evento publicado → consumido →
email) solo con líneas INFO. Y `git grep -l "LoggerFactory" -- '*/domain/*'` devuelve vacío.

---

## Decisiones ya tomadas (NO reabrir)

1. **Logback, jamás Log4j2** — decisión documentada en `docs/conventions.md` §Logging
   (unificación sobre Logback; Log4j2 descartado explícitamente).
2. **JSON estructurado: APLAZADO.** Sin collector/agregador (no hay Loki/ELK) es coste sin
   beneficio. Disparador: cuando exista agregador → `logging.structured.format.file: ecs`
   (nativo de Boot 3.4+/4, cero XML, cero dependencias). No implementar ahora.
3. **No repetir el MDC en el mensaje**: el patrón común ya pinta
   `[app,traceId,spanId,x-external-request-id,userId]`. El mensaje lleva IDs de NEGOCIO
   (orderId, eventId, sku, código de cupón), nunca traceId.
4. **Sin PII en logs** (misma regla que "sin PII en el bus"): ni emails, ni direcciones,
   ni payloads volcados. IDs y magnitudes ("3 líneas, total 42.50 EUR"), no dumps.
5. **No loguear lo que el framework ya sabe decir**: nada de "ejecutando query..." a mano —
   para eso se enciende `org.springframework.jdbc.core: DEBUG` puntualmente.
6. **El módulo domain JAMÁS tiene logger** (puro, sin dependencias — ni slf4j).
7. **El gateway se queda con cero logs de negocio** (cero lógica; el traceId une saltos).

## Tabla de criterio por nivel (va a conventions.md en el Chunk 1)

| Nivel | Criterio | Dónde vive |
|---|---|---|
| INFO | **Hito de negocio**: una línea por hecho funcional relevante, con IDs de negocio. Legible por soporte/PO | use cases (**application**) y pasos del pipeline de eventos (outbox guardado/publicado, evento consumido/procesado) |
| DEBUG | **Cómo técnico**: ramas internas, decisiones, datos no sensibles | adapters (**infrastructure**) |
| WARN | **Anomalía técnica recuperable / degradación**: evento a DLQ, retry, conflicto optimista reintentado | adapters |
| ERROR | Requiere intervención; siempre con la excepción como último argumento | exception handlers / adapters |
| — | Un **rechazo de negocio esperado** (cupón caducado, stock insuficiente, 404) NO es WARN: es INFO como mucho — el sistema diciendo "no" correctamente no es una anomalía | — |

---

## Chunk 1: Convención escrita (fuente de verdad)

### Task 1: Ampliar `docs/conventions.md` §Logging

**Archivos:** modificar `docs/conventions.md` (sección "Logging (unificado en los 6 servicios)")

- [ ] Añadir subsección "Qué se loguea y a qué nivel" con: la tabla de criterio de arriba,
      las decisiones 3-7 (MDC vs mensaje, sin PII, no duplicar framework, domain sin
      logger, gateway sin negocio), y la decisión 2 como "aplazado con disparador".
- [ ] Añadir el procedimiento de **cambio de nivel en caliente** (sustituye a "redeploy con
      DEBUG"): `curl -X POST http://localhost:8084/actuator/loggers/com.arqui.order
      -H 'Content-Type: application/json' -d '{"configuredLevel":"DEBUG"}'` (y `null` para
      restaurar). Verificar antes que `loggers` está en `management.endpoints.web.exposure`
      de cada micro; si no, añadirlo (es lectura/escritura local, aceptable en este repo).
- [ ] Mantener el estilo del doc: denso, con porqués, sin duplicar lo que ya dice la sección.

## Chunk 2: Higiene de niveles (10 min)

### Task 2: Silenciar ruido y corregir leaks de config

**Archivos:** `application.yml` y `application-local.yml` de los boot de order-ms,
product-ms, notification-ms, gateway (en `src/main/resources`, NUNCA `target/`)

- [ ] `org.apache.kafka: WARN` en default Y local de order-ms y notification-ms (los
      volcados de config del consumer en INFO son ruidosísimos).
- [ ] notification-ms: **quitar** `org.springframework.data.jdbc: DEBUG` del
      `application.yml` **default** (es un leak de config de debug; debe vivir solo en
      `-local` si se quiere).
- [ ] Gateway: verificar que tiene bloque `logging.level` coherente (`com.arqui.gateway:
      INFO` default / `DEBUG` local); añadirlo si falta.
- [ ] Los niveles `com.arqui.<ms>: DEBUG` (local) / `INFO` (default) ya existen — no tocar.

## Chunk 3: Instrumentar hitos de negocio (el grueso)

> Patrón para TODOS: logger `private static final Logger log =
> LoggerFactory.getLogger(Xxx.class);` en el **use case impl** (application), UNA línea
> INFO por hito, placeholders `{}` (nunca concatenación), IDs de negocio en el mensaje.
> Localizar cada use case con grep por nombre en `*/application/*/usecase/`.

### Task 3: order-ms (`com.arqui.order.application`)

- [ ] Checkout completado → `Pedido {} creado: {} líneas, total {} {}, cupón {}`
      (orderId, nLíneas, total, moneda, código o "sin cupón").
- [ ] Desenlace de pago (use case que maneja el callback del banco) →
      `Pedido {} → PAID` / `Pedido {} → PAYMENT_FAILED: {motivo}`.
- [ ] Expiración (el scheduler ya loguea en infra; añadir el hito en el use case si el
      scheduler solo delega) → `Pedido {} expirado: reserva de stock y canje liberados`.
- [ ] Canje/liberación de cupón (use cases de promotion) → `Cupón {} canjeado para pedido
      {}: descuento {} {}` / `Canje del cupón {} liberado (pedido {} {EXPIRED|FAILED})`.
- [ ] Rechazo de cupón en checkout → INFO (no WARN): `Cupón {} rechazado: {motivo}`.

### Task 4: product-ms (`com.arqui.product.application`)

- [ ] Producto publicado → `Producto {} ({}) publicado` (id, sku).
- [ ] Precio cambiado → `Precio de {} actualizado: {} → {} {}`.
- [ ] Producto descatalogado → `Producto {} descatalogado`.
- [ ] Creación/edición de borrador: DEBUG, no INFO (no son hitos de la tienda).

### Task 5: notification-ms — solo revisar

- [ ] Ya tiene ~44 llamadas (fase 3). Verificar contra la tabla de criterio: hitos en INFO
      (evento consumido, email enviado), técnica en DEBUG, DLQ en WARN. Ajustar solo
      desviaciones evidentes; no reescribir.

### Task 6: Guardarraíl ArchUnit

- [ ] En los micros con suite ArchUnit (order, product): regla que prohíbe slf4j en domain:
      `noClasses().that().resideInAPackage("..domain..").should().dependOnClassesThat().resideInAPackage("org.slf4j..")`.

## Chunk 4: Verificación E2E

- [ ] Arrancar el stack local (`start-all.sh`), ejecutar una compra completa con cupón
      (web o Postman: login → carrito → cupón → checkout → callback del banco).
- [ ] Capturar el `X-Trace-Id` de la respuesta del checkout y hacer grep sobre los logs de
      order-ms y notification-ms: la secuencia INFO debe narrar la compra completa.
- [ ] Repetir con un cupón caducado: el rechazo aparece como INFO, no WARN.
- [ ] `mvn test` en verde en los micros tocados (las reglas ArchUnit nuevas incluidas).

---

## Fuera de alcance (con disparador)

- **JSON estructurado** → cuando haya collector (decisión 2).
- **user-ms / catalog-ms** → misma convención, pasada aparte cuando se toquen por otra razón.
- **Access-log del gateway** → solo si aparece necesidad operativa real.
- **billing-ms** → nace ya con esta convención cuando se implemente
  ([arqui-billing-ms/docs/design.md](../../arqui-billing-ms/docs/design.md) hereda conventions.md).
