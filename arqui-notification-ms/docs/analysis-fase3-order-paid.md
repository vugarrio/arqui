# Análisis de negocio — Fase 3: notification-ms consume `OrderPaid`

> **Salida del analista (fase 3).** Entrada: [../../docs/architecture.md](../../docs/architecture.md)
> (tabla de fases), [../../arqui-order-ms/contracts/order-paid.v1.schema.json](../../arqui-order-ms/contracts/order-paid.v1.schema.json)
> (el contrato real a consumir), [../../arqui-order-ms/docs/design.md](../../arqui-order-ms/docs/design.md)
> (decisión 7: por qué el evento no lleva email; §4.5: el patrón de consumer a copiar),
> y el propio micro ([AGENTS.md](../AGENTS.md), dominio `Notification` y canales existentes).
>
> Criterio de hecho de la fase: **"email real (mailpit) tras comprar"**.

---

## 1. Bounded context: reaccionar a la compra, no participar en ella

**Qué ES la fase 3 para notification-ms**: consumir `OrderPaid` del topic
`arqui.order.events` y, por cada pedido pagado, enviar UN email de confirmación al
comprador que incluya la entrega de los productos digitales. Todo **fuera del camino
crítico de compra**: el pedido ya está pagado cuando este contexto se entera; un fallo
aquí jamás afecta al checkout.

**Qué NO es**:
- No toca el checkout ni el pedido (order-ms es el dueño; esto es solo reacción).
- No es dueño de usuarios (user-ms lo es; aquí solo se *resuelve* un email).
- No es un servicio de descargas (la entrega digital de fase 3 es la mínima demostrable,
  ver §4).
- No cambia el modelo del micro: el dominio `Notification` existente (canal EMAIL,
  `RecipientContact`, estados SENT/FAILED) ya modela exactamente lo que ocurre. El consumer
  es **una puerta de entrada nueva hacia el caso de uso `SendNotificationUseCase` que ya
  existe** — no un subsistema paralelo.

Encaje verificado con el código actual: `SendNotificationCommand(userId, channel, priority,
content, recipient)` — el consumer solo necesita construir ese comando. La única pieza que
el evento no trae es `recipient` (el email). De ahí la decisión central:

## 2. Resolución del destinatario (LA decisión de la fase)

`OrderPaid` lleva `userId` (UUID) y **nunca email** — decisión 7 del diseño de order-ms
(sin PII en el bus: retención de Kafka, DLQs y logs no deben contener emails). Opciones
reales para resolver `userId → email`:

| Opción | Qué exige | A favor | En contra |
|---|---|---|---|
| **(a) REST a user-ms fuera del camino crítico** ✅ recomendada | `GET /users/{id}` ya existe y devuelve `email` (verificado en su contrato); notification-ms necesita UN JWT válido (el endpoint no exige rol, solo autenticación) | Cero trabajo en otros micros; usa una API ya operativa; el dato siempre fresco (email actualizado); coherente con la puerta que la propia decisión 7 dejó abierta | Dependencia síncrona de user-ms **post-compra** (mitigable: retry + DLQ, ver §6); hay que resolver la identidad servicio-a-servicio (abajo) |
| (b) Réplica local de usuarios vía eventos | Que user-ms publique `UserRegistered/UserUpdated` (HOY NO EXISTE: user-ms no tiene producer, ni outbox, ni contratos) + backfill de usuarios existentes + tablas réplica aquí | Sin dependencia síncrona de nadie; el patrón "réplica" ya está rodado (order-ms) | El trabajo grande cae en OTRO micro (user-ms, línea Boot 3 conservadora); trae PII a una segunda BD (más superficie de privacidad, no menos); desproporcionado para "un email tras comprar" |
| (c) Endpoint interno sin auth en user-ms | Abrir `GET /users/{id}` (o variante interna) como permitAll | Trivial | Rompe defensa en profundidad (driver explícito del monorepo): cualquiera con red podría enumerar emails. Descartada |
| (d) Meter el email en OrderPaid v2 | Subir el schema | Elimina el problema | Reintroduce la PII en el bus que la decisión 7 evitó a conciencia. Descartada: sería revertir una decisión buena por comodidad |

**Recomendación: (a)** — llamada REST a user-ms al procesar el evento, con estas reglas:

- **Identidad servicio-a-servicio (interim honesto hasta la fase 5/OAuth2)**: una **cuenta
  de servicio** sembrada en user-ms (p. ej. `svc-notification@empresa.com`, rol ROLE_USER
  basta — el endpoint no exige más). notification-ms hace `POST /auth/login` al arrancar,
  cachea el token (~15 min de vida) y re-loguea ante 401. Cuando llegue Keycloak (fase 5),
  esta cuenta se sustituye por client-credentials **sin tocar el consumer** (queda detrás
  de un port `UserDirectory`). El password vive en configuración local/variable de entorno,
  como el secreto HMAC del banco mock — mismo nivel de rigor, misma provisionalidad asumida.
- **El email no se persiste** en notificationdb como columna propia del pedido: se resuelve,
  se usa para el envío y queda únicamente donde ya quedaba hoy (el `RecipientContact` de la
  `Notification` enviada, que es el registro legítimo de "a quién se envió").
- **Caché**: ninguna en fase 3. Un email por compra no justifica caché de PII; si el volumen
  lo pidiera, sería una caché in-memory corta, jamás tabla.

## 3. El email de confirmación

Todo el contenido de negocio **ya viaja en el evento** (event-carried state transfer);
no hay que consultar a order-ms nada:

| Bloque | Fuente en el payload |
|---|---|
| Asunto: "Confirmación de tu pedido {orderId-corto}" | `orderId` |
| Fecha de pago | `paidAt` |
| Líneas: nombre × cantidad — precio unitario | `lines[].name/quantity/unitPrice` |
| Total y desglose de IVA (base + cuota por tipo) | `total`, `taxTotal`, `taxBreakdown[]` |
| Sección "Tus descargas" (solo si hay líneas digitales) | `lines[].digitalAssetRef` (type=DIGITAL) |

- **Formato: texto plano** en fase 3 (lo que el canal email existente ya envía por SMTP a
  mailpit). HTML con plantilla es fase 4+ ("checkout pulido" es del front; el email bonito
  no es criterio de hecho). El desglose de IVA en texto tabulado es perfectamente legible.
- **Remitente**: `tienda@arqui.local` (configurable en el canal; mailpit acepta cualquiera).
- **Idioma**: castellano fijo en fase 3 [ASUNCIÓN F3-A2].
- **Un pedido = UN email**, también en pedidos mixtos (físico+digital): la sección de
  descargas se añade al mismo email de confirmación. Dos emails por una compra es spam y
  dos oportunidades de fallo. La dirección de envío física NO aparece (el evento no la trae,
  y no hace falta para confirmar; el detalle completo está en la web, "Mis pedidos").

## 4. Entrega digital (la mínima honesta)

`digitalAssetRef` es una referencia opaca (URL o identificador de artefacto) que product-ms
exige para publicar un producto digital y que viaja en la línea del evento. En fase 3,
**entregar = incluir la referencia como enlace en la sección "Tus descargas" del email**.

- Es el criterio de hecho de la fase ("email real tras comprar") aplicado al digital: el
  comprador recibe algo accionable sin que exista un servicio de descargas.
- **Lo que NO se hace en fase 3** (y se anota como deuda consciente para fase 4): URLs
  firmadas/caducables, control de nº de descargas, streaming del artefacto autenticado.
  Si el `digitalAssetRef` real fuera un recurso protegido, el enlace de fase 3 lo mostraría
  igualmente — es una demo de flujo, no un DRM.
- Pedido 100 % digital: el email es la entrega completa (coherente con order-ms, que ya lo
  marca DELIVERED al pagar, A-7 de su análisis).

## 5. Casos de uso (pocos y con el dominio existente)

| UC | En lenguaje de negocio | Mecánica |
|---|---|---|
| **UC-F3-1 Procesar OrderPaid** (el único nuevo) | "Cuando un pedido queda pagado, el comprador recibe su email de confirmación con sus descargas, exactamente una vez por pedido" | Consumer (adapter Kafka) → idempotencia por `eventId` → resolver email (§2) → componer contenido (§3/§4) → **invocar `SendNotificationUseCase` existente** (canal EMAIL, prioridad HIGH) |
| UC existentes | El envío, su persistencia como `Notification`, el estado SENT/FAILED y su consulta ya están implementados | Sin cambios |

El dominio actual no necesita ni un tipo nuevo: `Notification` con canal EMAIL y
`NotificationContent` (asunto+cuerpo) modela el email de confirmación tal cual. Si arch21
quiere trazar el origen ("esta notificación nació de tal pedido"), la opción barata es
usar el campo de contenido/metadata existente antes que ampliar el agregado [DECISIÓN
ABIERTA D-F3-2].

## 6. Fallos y reintentos (patrón order-ms §4.5, adaptado)

| Fallo | Comportamiento |
|---|---|
| Evento duplicado (at-least-once del relay) | No-op por `processed_events` (dedupe por `eventId`, misma tx que el registro del envío) — **exactamente un email por pedido** es la promesa de UC-F3-1 |
| Payload malformado / `schemaVersion` desconocida | DLQ **propia** `arqui.notification.dlq.order-events` sin tumbar el listener (DefaultErrorHandler + DLT, como order-ms) |
| user-ms caído al resolver el email | **Retry con backoff** en el consumer (el retraso es aceptable: ya estamos post-compra) y, agotados los reintentos, DLQ. El evento NO se pierde: reprocesar la DLQ cuando user-ms vuelva reenvía el email |
| SMTP (mailpit) caído | Lo que el canal email haga hoy (la `Notification` queda FAILED con su `NotificationFailedEvent` in-process). No se reintenta desde Kafka: el fallo es del canal, no del consumo — reintentarlo es una mejora del micro, no de esta fase |
| Contract test | El consumer valida contra `arqui-order-ms/contracts/order-paid.v1.schema.json` (mismo patrón productor↔consumidor que order-ms↔product-ms) |

## 7. Asunciones (PO) y decisiones abiertas (arch21)

**Asunciones para el PO:**

| # | Asunción | Impacto si cambia |
|---|---|---|
| F3-A1 | La cuenta de servicio en user-ms (interim hasta OAuth2/fase 5) es aceptable como identidad servicio-a-servicio | Medio: la alternativa seria (client credentials) exige adelantar Keycloak |
| F3-A2 | Email en castellano, texto plano, remitente `tienda@arqui.local` | Bajo: plantilla/i18n es incremental |
| F3-A3 | Entrega digital fase 3 = enlace del `digitalAssetRef` en el email (sin URLs firmadas ni límite de descargas) | Bajo hoy; si el artefacto fuera sensible de verdad, adelantar la parte de URLs firmadas de fase 4 |
| F3-A4 | Un solo email por pedido (mixtos incluidos) | Nulo técnico; es política de comunicación |

**Decisiones abiertas a arch21:**

1. **D-F3-1**: dónde vive el consumer en la estructura existente de notification-ms
   (¿nuevo submódulo `-messaging` junto a `-rest`/`-channels`/`-persistence`, o paquete en
   uno existente?) y dónde la tabla `processed_events` (nueva migración Liquibase en
   notificationdb).
2. **D-F3-2**: cómo trazar pedido→notificación sin ampliar el agregado (metadata en
   contenido vs columna nueva).
3. **D-F3-3**: el port de resolución de identidad (`UserDirectory` o similar) y el adapter
   REST con la cuenta de servicio (manejo del ciclo del token: login, caché ~15 min, 401 →
   re-login). Dónde encaja en la estructura de ports `output/` del micro.
4. **D-F3-4**: composición del cuerpo del email — ¿en application (caso de uso nuevo fino
   que orquesta resolver+componer+enviar) o en el adapter del consumer? Criterio sugerido:
   la composición es lógica de presentación del canal, pero la orquestación
   (resolver→componer→enviar exactamente-una-vez) huele a caso de uso.

---

*Resumen de decisiones de análisis:* **(1)** destinatario por REST a user-ms fuera del
camino crítico con cuenta de servicio interina (recomendada frente a réplica de usuarios:
el trabajo grande caería en user-ms y duplicaría PII); **(2)** el consumer es una puerta de
entrada nueva al `SendNotificationUseCase` existente — el dominio del micro no cambia;
**(3)** un solo email por pedido, texto plano, con todo el contenido sacado del evento
(cero llamadas a order-ms); **(4)** entrega digital = enlace del `digitalAssetRef` en el
email (deuda consciente: URLs firmadas en fase 4); **(5)** idempotencia por `eventId` +
DLQ propia + retry con backoff si user-ms no responde — exactamente un email por pedido.
