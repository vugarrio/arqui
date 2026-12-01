# Deuda técnica — Monorepo `arqui`

Registro único de lo que sabemos que está mal o incompleto, con **por qué importa** y **cómo
se cierra**. No es un backlog de mejoras ni una lista de deseos: aquí solo entra lo que ya
tiene un coste real o lo tendrá bajo carga.

- **Última revisión:** 2026-12-01 (**D-6 cerrada**: catalog-ms sale del repo — es un proyecto de
  terceros que solo se usa en local —, así que la deuda deja de aplicar. **D-14 reescrita**: sin
  la caché de catalog-ms el carrito ya no compite con una caché, pero `allkeys-lru` y la falta
  de AOF le siguen aplicando). Anterior, 2026-09-30 (D-14 abierta). Anterior, 2026-08-12
  (D-5 cerrada: `StockItem` pasa a raíz plana, reservas por
  INSERT/UPDATE directo. D-9 cerrada: `JdbcClient` preferente documentado y adoptado en los
  11 adapters mecánicos; los 2 que escriben por lotes se quedan en
  `NamedParameterJdbcTemplate.batchUpdate`, excepción nombrada en conventions.md. D-10 cerrada:
  `StockMovementId` en el dominio, y §9.1 vuelve a UUIDv7 como regla única del monorepo. D-1
  cerrada: notification-ms sin Spring ni Lombok más allá de `@Slf4j` en `application`, los 7
  use cases pasan a `@Bean` en `bootstrap` sin `transactional(...)` — hay I/O externo entre
  saves, envolverlo sería el antipatrón —, `SseConnection` propio sin `SseEmitter` en el
  puerto, y los 8 puertos + 9 adaptadores renombrados a la convención `<Tecnología><Puerto>`.
  D-3 cerrada: `StockInvariantConcurrencyIT` — N checkouts concurrentes contra el mismo
  producto nunca sobrevenden y los perdedores reciben `InsufficientStockException`, no un
  error de lock; y dos productos cruzados bajo checkouts concurrentes no producen deadlock.
  D-7 cerrada: `ArchitectureTest` en user-ms (7 reglas — sin las 3 de naming de tecnología,
  desviación deliberada y documentada en §0/§5, no un hueco) y en notification-ms (9 reglas,
  paridad con product-ms/order-ms/billing-ms); de paso, `NotificationPersistenceRepository`
  → `SpringDataNotificationRepository`, hallazgo nuevo que el propio test sacó a la luz).
  **D-13 cerrada:** los 7 módulos raíz propios (user, notification, order, product, billing,
  gateway, platform) migrados a `groupId` plano `es.ugarrio.arqui` + paquete
  `es.ugarrio.arqui.<contexto>` — incluye notification-ms (`com.empresa.notification`, paquete
  genérico heredado) y revoca `com.arqui.<contexto>` (convención objetivo anterior, fijada
  en el design.md de product-ms y heredada por order-ms/billing-ms/platform, incorrecta por
  presuponer la propiedad de `arqui.com`). 541 `.java` reubicados, `ArchitectureTest` de cada
  micro actualizado en el mismo commit, y las referencias cruzadas a `arqui-platform-bom`/
  `arqui-security-starter` corregidas en los 4 micros que los consumen. `catalog-ms` quedó fuera
  de alcance (proyecto de terceros). Tabla final en
  [conventions.md](conventions.md#coordenadas-maven-y-raíces-de-paquete). Se descartó, por
  estética pura contra ~1000 ocurrencias, el rename de los `artifactId` `-ms` → `-service`.
- **Regla:** una deuda que se **cierra** (el problema deja de existir) **se borra de aquí**, no
  se marca como hecha. El histórico lo da git. Los identificadores **no se reutilizan ni se
  renumeran**: un hueco en la serie (hoy falta D-8) significa que esa deuda se cerró.
- **Aparcada ≠ cerrada.** Una deuda cuyo arreglo se descarta conscientemente **sigue aquí**,
  marcada como aparcada y con el coste que se asume escrito: el problema no ha desaparecido,
  solo hemos decidido convivir con él. Borrarla haría creer que se resolvió. Hoy no hay ninguna.
- **Toda entrada declara por qué sigue abierta** (columna del índice), y la respuesta honesta
  suele ser una de tres: *alcance* (es grande), *bloqueo* (depende de otra), o *decisión* (no
  se va a hacer). "Falta tiempo" no es un motivo — si nadie lo ha escrito todavía y no hay
  bloqueo, eso es lo que hay que poner.
- Lo que ya está decidido y documentado **no** es deuda: el criterio vive en
  [conventions.md](conventions.md) y [architecture.md](architecture.md).

## Índice por severidad

| # | Deuda | Micro(s) | Severidad | Por qué sigue abierta |
|---|---|---|---|---|
| [D-14](#d-14--carritos-en-un-redis-configurado-como-caché) | Carritos (datos) en un Redis configurado como caché: expulsables por LRU y sin AOF | order-ms (+ notification-ms comparte instancia) | Baja hoy · Media con despliegue real | **Sin bloqueo: nadie lo ha abordado todavía.** Detectada el 2026-09-30. Solo hay configuración de Redis en el compose local; la decisión real llega con el primer despliegue |

---

## D-14 — Carritos en un Redis configurado como caché

**Severidad: baja hoy, media con despliegue real** · `arqui-order-ms` (instancia compartida con
`arqui-notification-ms`) · Detectada 2026-09-30 · Reescrita 2026-12-01

**Qué pasa.** Hay **una sola** instancia de Redis para dos usos de naturaleza distinta. En
[`docker/docker-compose.yml`](../docker/docker-compose.yml) arranca con
`--maxmemory 256mb --maxmemory-policy allkeys-lru` y sin AOF (persistencia por defecto: solo
instantáneas RDB):

| Uso | Micro | Naturaleza | ¿Le va bien `allkeys-lru`? |
|---|---|---|---|
| Pub/Sub `web-notifications` | notification-ms | Mensajería efímera, no ocupa claves | ✅ Indiferente |
| Carrito `cart:{cartId}` (TTL deslizante 7 días) | order-ms | **Dato**: Redis es su única copia ([`RedisCartRepository`](../arqui-order-ms/arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-persistence-redis/src/main/java/es/ugarrio/arqui/order/infrastructure/persistence/cart/adapter/RedisCartRepository.java)) | ❌ No |

**Por qué importa.** Si la memoria llega al límite, Redis expulsa claves por LRU, y hoy las
únicas claves son carritos: un carrito vivo puede desaparecer sin error ni log; el cliente
simplemente lo encuentra vacío. Hasta 2026-12-01 además competía con la caché de catalog-ms;
ese conflicto volverá si algún día se añade una caché a esta instancia (p. ej. la del
servicio de masterdata de una fase futura). Y sin AOF, una caída del proceso pierde lo escrito desde la
última instantánea. Hoy el riesgo es bajo (volumen de desarrollo muy por debajo de 256 MB y
compose solo local), pero **es la única configuración de Redis del repo**: en cloud los micros
solo reciben `REDIS_HOST`, sin decisión escrita sobre política ni persistencia. El primer
despliegue real heredará esta configuración si nadie la revisa.

**Separar bases lógicas (`SELECT n`) no lo arregla**: `maxmemory` y la política de expulsión son
de la instancia, no de la base.

**Cómo se cierra** (de menor a mayor coste):

1. **Mientras Redis solo guarde carritos (hoy):** `noeviction` (Redis rechaza escrituras antes
   que borrar) y `appendonly yes` + `appendfsync everysec` en la misma instancia.
2. **Si vuelve a haber una caché:** separar instancias por naturaleza del dato. Una de **caché**
   (`allkeys-lru`, sin persistencia) y, si se quiere, el Pub/Sub; otra de **datos** para los
   carritos, con la configuración del punto 1.
3. En ambos casos, dejar escrita la decisión en [architecture.md](architecture.md) para que el
   despliegue cloud la herede, y una alerta sobre `used_memory` frente a `maxmemory`.

