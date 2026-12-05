# Entrega de notificaciones Web (SSE) en despliegue multi-pod

> **Estado:** Implementado en fase 5 (2026-07-18) — salvo la ingesta Kafka (§4), que sigue
> siendo futura. Fanout conmutable con `notification.web.fanout=redis|local` (default `redis`).
> Divergencias menores sobre la propuesta: la retirada de emitters del registro es condicional
> por identidad (`remove(userId, emitter)`, evita que el callback tardío de una conexión
> reemplazada borre la nueva) y el catch-up de no leídas (§6) entrega SIEMPRE por el registro
> local del pod que abre el stream — nunca atraviesa el fanout.
>
> **Nombres (actualizado 2026-09-30):** el diseño se escribió antes de D-1 (puertos y adapters
> renombrados a `<Tecnología><Puerto>`) y D-13 (paquete `com.empresa.notification` →
> `es.ugarrio.arqui.notification`). Las §3 a §9 ya usan los nombres del código; la §1 conserva
> los del MVP porque describe ese estado. Correspondencia:
>
> | En el diseño original | En el código |
> |---|---|
> | `WebSseNotificationOutAdapter` | [`SseWebNotification`](../arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/es/ugarrio/arqui/notification/channels/web/SseWebNotification.java) (fanout `local`) |
> | `RedisPublishingWebAdapter` | [`RedisWebNotification`](../arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/es/ugarrio/arqui/notification/channels/web/RedisWebNotification.java) (fanout `redis`) |
> | `LocalSseEmitterRegistry` | [`LocalSseConnectionRegistry`](../arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/es/ugarrio/arqui/notification/channels/web/LocalSseConnectionRegistry.java) |
> | `WebNotificationOutPort` | [`WebNotification`](../arqui-notification-ms-application/src/main/java/es/ugarrio/arqui/notification/output/WebNotification.java) |
> | `SseEmitterRegistryPort` | [`SseConnectionRegistry`](../arqui-notification-ms-application/src/main/java/es/ugarrio/arqui/notification/output/SseConnectionRegistry.java) (ya no expone `SseEmitter`: usa `SseConnection`) |
> | `SaveNotificationOutPort` | [`NotificationSaver`](../arqui-notification-ms-application/src/main/java/es/ugarrio/arqui/notification/output/NotificationSaver.java) |
>
> **Ámbito:** `arqui-notification-ms`, canal Web (Server-Sent Events)
> **Decisión final (arquitectura mixta, cada tecnología en su sitio):**
> - **Ingesta dual** — REST (actual) **+** Kafka (opcional), dos adapters de entrada
>   al **mismo** caso de uso. Ver §4.
> - **Distribución entre pods** — **Redis Pub/Sub** (fanout efímero). Ver §5.
> - **Durabilidad y replay** — **Postgres** (el que ya existe): al reconectar, se
>   reenvían las notificaciones **no leídas**. *No* se usa una Redis List. Ver §6.

## 1. Contexto y problema

El canal Web entrega notificaciones en tiempo real al navegador mediante
**Server-Sent Events (SSE)**. La implementación del MVP
(`WebSseNotificationOutAdapter`, hoy [`SseWebNotification`](../arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/es/ugarrio/arqui/notification/channels/web/SseWebNotification.java))
mantenía las conexiones activas en un mapa **en memoria del proceso**:

```java
private final ConcurrentMap<String, SseEmitter> activeEmitters = new ConcurrentHashMap<>();
```

Un `SseEmitter` es una **conexión HTTP/TCP viva** que termina físicamente en un
pod concreto. No es serializable y no se replica entre instancias.

En un despliegue con varias réplicas (K8s), esto falla de forma **silenciosa**:

```mermaid
flowchart LR
    Ana["🌐 Web Ana"] -. "SSE abierta" .-> P1
    subgraph P1["Pod 1"]
        E1["activeEmitters<br/>{ana → emitter} ✓"]
    end
    POST["POST /notifications<br/>(para Ana)"] --> P2
    subgraph P2["Pod 2"]
        E2["activeEmitters = {} VACÍO<br/>push(ana) → null<br/>✗ NUNCA LLEGA"]
    end
```

Si la app de Ana abrió su SSE contra el Pod 1, pero el envío dirigido a Ana lo
procesa el Pod 2, el `push()` del Pod 2 busca a Ana en su mapa local, no la
encuentra (`null`), registra "no hay emitter activo" y **persiste la notificación
como enviada**. Ana nunca la ve en tiempo real. Bug silencioso — el peor tipo.

El propio código del MVP documentaba la limitación (comentario ya retirado del adapter):

```java
// Limitaciones conocidas del MVP:
// - No funciona en despliegues multi-instancia: el emitter vive en memoria de un nodo.
//   Para produccion multi-instancia usar Redis Pub/Sub o similar para fanout entre nodos.
```

## 2. Tres problemas distintos, tres tecnologías

El error recurrente es meter un único broker "para todo". En realidad hay **tres
problemas independientes**, y cada uno tiene su herramienta óptima:

| Problema | Pregunta | Tecnología |
|---|---|---|
| **Ingesta** | ¿por dónde entra la orden de enviar al micro? | REST · **Kafka** (opcional) |
| **Distribución** | ¿qué pod tiene la conexión SSE del usuario? | **Redis Pub/Sub** |
| **Durabilidad** | ¿cómo recupera el usuario lo que llegó mientras estaba desconectado? | **Postgres** (ya existe) |

### El anti-patrón a evitar: la app NO escucha de la cola

La app **nunca** se conecta a Kafka ni a Redis. El transporte hacia el navegador
**siempre es SSE**, contra un pod concreto. Conectar miles de clientes como
consumers de un broker (protocolo binario sobre TCP, rebalanceos constantes,
brokers expuestos a Internet) es un error de seguridad y de escala.

### Kafka tiene un sitio (ingesta) y un no-sitio (distribución)

Conviene separar dos usos de Kafka que no son lo mismo:

- ✅ **Kafka como ingesta** (productor externo → micro): legítimo. Es un adapter
  de entrada más. Ver §4.
- ❌ **Kafka como bus de distribución entre pods**: mala elección. Para hacer
  broadcast a *todos* los pods exigiría un `group.id` único por pod, con offsets
  huérfanos y durabilidad inútil para un evento que caduca en segundos. Ese trabajo
  lo hace Redis mejor. Ver §5.

## 3. Arquitectura final de punta a punta

```mermaid
flowchart TB
    subgraph ING["1 · INGESTA (dual) — adapters de entrada"]
        direction LR
        REST["NotificationRestController<br/>POST /notifications"]
        KAFKA["KafkaNotificationConsumer<br/>topic: notifications.inbound"]
    end

    UC["SendNotificationUseCase<br/>(puerto in · SIN CAMBIOS)"]
    REST --> UC
    KAFKA --> UC

    DOM["Notification.create()<br/>(dominio puro)"]
    PG[("Postgres<br/>NotificationSaver")]
    UC -->|"2 · crea"| DOM
    UC -->|"3 · persiste (durabilidad)"| PG

    PUB["RedisWebNotification<br/>WebNotification.push()"]
    UC -->|"4 · push"| PUB

    REDIS{{"5 · Redis Pub/Sub<br/>channel: web-notifications"}}
    PUB -->|"PUBLISH"| REDIS

    subgraph POD1["Pod 1 · tiene la conexión de Ana"]
        L1["RedisWebNotificationListener"]
        R1["LocalSseConnectionRegistry<br/>{ana → emitter} ✓"]
        L1 --> R1
    end
    subgraph POD2["Pod 2 · no la tiene"]
        L2["RedisWebNotificationListener"]
        R2["LocalSseConnectionRegistry = {} ✗ ignora"]
        L2 --> R2
    end
    REDIS -->|"6 · broadcast"| L1
    REDIS -->|"6 · broadcast"| L2

    ANA["🌐 Web React (Ana)"]
    R1 -->|"7 · emitter.send() vía SSE"| ANA

    classDef infra fill:#2d3748,stroke:#63b3ed,color:#fff
    classDef domain fill:#1a365d,stroke:#90cdf4,color:#fff
    classDef store fill:#22543d,stroke:#68d391,color:#fff
    class REST,KAFKA,PUB,REDIS,L1,L2,R1,R2 infra
    class DOM,UC domain
    class PG store
```

**Clave:** la notificación entró por **Pod 2**, pero la conexión de Ana vive en
**Pod 1**. Redis hace que *todos* los pods se enteren (paso 6); solo el que tiene
la conexión entrega (paso 7). Da igual qué pod —o qué ingesta— originó el envío.

### ¿Y si Ana estaba desconectada? — Replay al reconectar (Postgres)

La notificación ya quedó persistida en Postgres (paso 3) *aunque nadie la
entregara en vivo*. Cuando Ana reabre la web, el `stream` hace catch-up:

```mermaid
flowchart LR
    ANA["🌐 Web React (Ana)<br/>reconecta"] -->|"GET /notifications/stream"| CTRL["NotificationRestController<br/>.streamNotifications()"]
    CTRL -->|"a · register"| REG["LocalSseConnectionRegistry<br/>(este pod)"]
    CTRL -->|"b · consulta NO LEÍDAS"| PG[("Postgres")]
    PG -->|"c · notificaciones pendientes"| CTRL
    CTRL -->|"d · catchUp(): send() de cada pendiente"| ANA

    classDef store fill:#22543d,stroke:#68d391,color:#fff
    class PG store
```

Así, lo que llegó mientras estaba desconectada no se pierde: vive en Postgres y se
le entrega al reconectar. El `id` de cada evento SSE permite al cliente deduplicar
si recibió alguna en vivo.

## 4. Ingesta dual: REST + Kafka

Dos adapters de **entrada** que invocan el **mismo** puerto in
(`SendNotificationUseCase`). El dominio y la aplicación no saben —ni les importa—
por dónde entró la petición; cada adapter solo traduce su formato a
`SendNotificationCommand`.

```mermaid
flowchart LR
    EXT["Sistema externo<br/>(alto volumen / desacoplado)"] -->|"Avro"| TOPIC{{"Kafka topic<br/>notifications.inbound"}}
    TOPIC --> KL["KafkaNotificationConsumer<br/>(adapter in)"]
    CLI["Cliente / panel / cron"] -->|"JSON"| RC["NotificationRestController<br/>(adapter in)"]
    KL --> UC["SendNotificationUseCase"]
    RC --> UC
    UC --> DOM["dominio + casos de uso<br/>(sin cambios)"]
```

**Cuándo activar la ingesta Kafka** (hoy basta con REST; Kafka se justifica cuando
se cumple alguno de estos gatillos):

- Aparece un **productor externo** que publica eventos de notificación.
- Se necesita **absorber picos** que el micro no puede procesar síncrono.
- Se quiere **replay ante caída** del consumidor (reprocesar el topic).

Mientras no se cumpla ninguno, el `KafkaNotificationConsumer` puede quedar escrito
pero desactivado (sin broker desplegado). La forma hexagonal no cambia: es añadir
un adapter, no tocar el núcleo. Vive en un módulo de entrada propio
(`arqui-notification-ms-infra-input-kafka`), tal como ya anticipa la sección
**"Fase futura — Integración Kafka"** del [README](../README.md) del micro; el
contrato de entrada se definiría como un Avro schema (`NotificationRequestedEvent`).

> **Coste honesto:** Kafka no es gratis (broker, Avro/serialización, BOM,
> operación). Como segunda ingesta para integración por eventos es defendible, pero
> se asume conscientemente, no "porque sí".

## 5. Distribución entre pods: Redis Pub/Sub (no Kafka)

| | **Redis Pub/Sub** | **Kafka como bus de distribución** |
|---|---|---|
| Modelo | Fire-and-forget, broadcast efímero | Log persistente, consumer groups |
| ¿Encaja con SSE? | ✅ Si no hay conexión, el evento se pierde — **igual que SSE** | ⚠️ Semántica chocante |
| Entrega a "todos los pods" | Nativo: todos los suscriptores reciben | Requiere **un `group.id` por pod** |
| Persistencia | No (la durabilidad la pone Postgres, §6) | Sí, pero inútil para un evento que caduca en segundos |
| Latencia | < 1 ms | ~decenas de ms (viaje a disco) |
| Infra | **Ya disponible** (Redis en el compose) | Añadir cluster Kafka + KRaft |

Kafka brilla con **consumer groups**: reparte particiones para que *cada mensaje lo
procese UNA instancia*. Para distribución se quiere lo **contrario** —que *todas*
las instancias vean *todos* los mensajes— porque no se sabe cuál tiene la conexión.
Forzar ese broadcast en Kafka genera offsets huérfanos (los pods mueren constante
en K8s) y durabilidad que no se aprovecha.

> Para fanout efímero de eventos en tiempo real, Redis Pub/Sub es el estándar de la
> industria (es lo que hace, por ejemplo, el Redis adapter de Socket.IO).

### Conexión Redis: a implementar (hoy NO existe en este micro)

> ⚠️ `arqui-notification-ms` **no tiene Redis** todavía: ni dependencia, ni
> configuración, ni cliente. Toda la conexión es parte del trabajo pendiente. El
> micro `arqui-catalog-ms` ya lo usa (para caché) y sirve de **patrón de referencia**.

Hay que añadir tres cosas:

1. **Dependencia** en el módulo `infra-output-channels` (igual que catalog en su
   módulo de persistencia):

   ```xml
   <dependency>
       <groupId>org.springframework.boot</groupId>
       <artifactId>spring-boot-starter-data-redis</artifactId>
   </dependency>
   ```

2. **Configuración de conexión** en `bootstrap/application.yml`, con variables de entorno
   (mismo estilo que el `application.yaml` de catalog-ms):

   ```yaml
   spring:
     data:
       redis:
         host: ${REDIS_HOST:localhost}
         port: ${REDIS_PORT:6379}
   ```

   El servicio Redis ya está disponible en el `docker-compose` del workspace
   (`:6379`), así que no hay que añadir infraestructura nueva al compose.

3. **Beans de Pub/Sub** en una `@Configuration` de `infra-output-channels`:
   - `StringRedisTemplate` (o `RedisTemplate`) para el **PUBLISH** desde
     `RedisWebNotification`.
   - `RedisMessageListenerContainer` para el **SUBSCRIBE**, registrando el
     `RedisWebNotificationListener` sobre el canal `web-notifications`.

> En tests (sin Redis disponible) se excluye la autoconfiguración de Redis, igual
> que hace catalog en su `application.yaml` de test
> (`spring.autoconfigure.exclude: RedisAutoConfiguration`).

## 6. Durabilidad y replay: Postgres (no Redis List)

Para que un usuario desconectado recupere lo que se generó en su ausencia, **se
reutiliza la persistencia que ya existe** (`NotificationSaver` → Postgres).
**No** se introduce una Redis List de pendientes.

```mermaid
flowchart TB
    Q["¿Dónde guardo los pendientes<br/>de un usuario desconectado?"]
    Q --> PG["✅ Postgres (ya existe)"]
    Q --> RL["❌ Redis List nueva"]
    PG --> PGW["La notificación YA se persiste hoy.<br/>Replay = al reconectar, query de NO LEÍDAS.<br/>Cero infraestructura nueva."]
    RL --> RLW["TERCER sitio con la misma notificación.<br/>ACKs + TTL + idempotencia que gestionar.<br/>Otra fuente de inconsistencia."]

    classDef good fill:#22543d,stroke:#68d391,color:#fff
    classDef bad fill:#742a2a,stroke:#fc8181,color:#fff
    class PG,PGW good
    class RL,RLW bad
```

**Mecanismo:**

1. Toda notificación se persiste en Postgres en el momento del envío (ya ocurre).
2. Al abrir el SSE (`/notifications/stream`), además de registrar el emitter, se
   consultan las notificaciones **no leídas** del usuario y se le empujan.
3. El estado "leída" se gobierna con el `markAsRead` que **ya existe** en el
   dominio. No hace falta un estado nuevo de "entregada en vivo".

Redis se queda con lo que es bueno (broadcast efímero, §5); la durabilidad vive
donde ya está pagada (Postgres). Cada herramienta en su sitio, sin solapamiento.

> **Mejora opcional fina:** SSE soporta replay nativo vía la cabecera
> `Last-Event-ID` (el navegador reenvía el `id` del último evento recibido). El
> catch-up por "no leídas" suele bastar para una campanita in-app; `Last-Event-ID`
> se puede añadir si se quiere precisión por-evento.

## 7. Impacto en la arquitectura hexagonal: contenido

**No es un nuevo `NotificationChannel`** y **no toca el dominio**. El canal sigue
siendo `Web`. Los cambios son detalle de infraestructura.

### Lo que NO cambia (la fuerza de hexagonal)

- [`WebNotification`](../arqui-notification-ms-application/src/main/java/es/ugarrio/arqui/notification/output/WebNotification.java) (el port) — intacto.
- [`SendNotificationUseCaseImpl`](../arqui-notification-ms-application/src/main/java/es/ugarrio/arqui/notification/usecase/SendNotificationUseCaseImpl.java) — intacto, sigue llamando `webNotificationPort.push()`.
- El dominio — ni se entera.

### Piezas nuevas / modificadas en infraestructura

| Pieza | Módulo | Responsabilidad |
|---|---|---|
| **Conexión Redis** (dependencia + config + beans Pub/Sub) | `infra-output-channels` + `boot` | *Prerequisito*: hoy no existe. `spring-boot-starter-data-redis`, `spring.data.redis.*`, `StringRedisTemplate` + `RedisMessageListenerContainer` (§5) |
| `RedisWebNotification implements WebNotification` | `infra-output-channels` | El `push()` ya no busca local: `redisTemplate.convertAndSend("web-notifications", payload)` |
| `RedisWebNotificationListener` (`MessageListener`) | `infra-output-channels` | Suscrito al canal; al recibir, delega en el registro **local** (entrega solo si este pod tiene la conexión) |
| `LocalSseConnectionRegistry` | `infra-output-channels` | Extrae el `ConcurrentHashMap` + `register`/`remove` (implementa `SseConnectionRegistry`), el heartbeat y el `catchUp()` |
| Catch-up de no leídas | `infra-input-rest` (`streamNotifications`) | Al abrir el SSE, consulta Postgres y empuja pendientes (§6) |
| `KafkaNotificationConsumer` (adapter in) | `infra-input-kafka` (módulo nuevo) | *Opcional*: segunda ingesta → `SendNotificationUseCase` (§4) |

## 8. Robustez de la conexión (ortogonal al fanout) — implementada

- **Heartbeat / keep-alive (servidor).** `LocalSseConnectionRegistry.heartbeat()`
  envía un comentario SSE `:ping` a cada conexión cada
  `notification.web.heartbeat-ms` (25 s por defecto). Los load balancers e ingress
  de K8s cortan conexiones HTTP ociosas a los ~60 s; sin heartbeat, las conexiones
  SSE se caerían en producción aunque el fanout funcionara. Además, un `send`
  fallido delata la conexión muerta y la retira del registro. Por eso el stream no
  tiene timeout de servidor (`SSE_TIMEOUT_MS = 0`).
- **Reconexión (cliente).** `arqui-web` no usa `EventSource` nativo (no permite
  cabeceras y el stream exige `Authorization: Bearer`), sino
  `fetchEventSource` de `@microsoft/fetch-event-source`
  ([`useNotificationStream`](../../arqui-web/apps/web/src/features/notifications/hooks/useNotificationStream.ts)).
  Se desactiva su reintento interno, que reutilizaría el token ya caducado, y tras
  un error se reabre el stream a los 3 s releyendo el token vigente. El catch-up
  (§6) repone lo perdido y el `id` de cada evento deduplica los toasts.

## 9. Alternativa descartada: push nativo (FCM/APNs) — y cuándo reconsiderarla

Se evaluó **descartar SSE y usar Firebase Cloud Messaging (FCM) / APNs**. No aplica
al contexto actual.

### Por qué no, hoy

El cliente actual es la **web React (`arqui-web`)** y la notificación es **in-app en
tiempo real**. Los tres argumentos clásicos contra SSE en móvil **no aplican a un
navegador abierto**:

| Argumento contra SSE (válido en móvil) | ¿Aplica a la web React? |
|---|---|
| Doze mode / el SO mata la conexión en background | ✗ No hay background del SO en una pestaña abierta |
| Consumo de batería por socket persistente | ✗ Irrelevante en escritorio/navegador |
| Rotura de TCP al cambiar Wi-Fi ↔ 4G/5G | ✗ No es el caso de uso de un navegador |

### Distinción clave: no son sustitutos

SSE/WebSocket (in-app, foreground) y FCM/APNs (push del SO, background) resuelven
cosas **complementarias**. Las apps serias usan ambos. FCM no reemplaza a SSE;
cubre el hueco que SSE no puede (app cerrada).

### Cuándo reconsiderar FCM

El día que exista una **APK Android / app iOS nativa** con avisos en background, se
**añade** —no se migra— un canal nuevo: `NotificationChannel.Push` (dominio sealed)
+ `PushNotification` (puerto, application) + `FcmPushNotification` (infra), con el
`device_token` en BD. Convivirá con el canal Web/SSE. Decisión **aditiva y futura**.

## 10. Resumen

1. Hay un **bug real** en multi-pod, confirmado por el propio código.
2. La **app no escucha de la cola**: el transporte al navegador siempre es SSE
   contra un pod.
3. **Ingesta dual**: REST (hoy) + Kafka (opcional, adapters de entrada al mismo use
   case). Kafka se activa solo si aparece un productor externo / picos / replay.
4. **Distribución entre pods**: Redis Pub/Sub (broadcast efímero, < 1 ms). Kafka
   encaja mal como bus de distribución. **Redis no existe hoy en el micro**: hay
   que añadir dependencia, configuración y beans Pub/Sub (catalog como referencia).
5. **Durabilidad y replay**: Postgres (el que ya existe), catch-up de **no leídas**
   al reconectar. **No** Redis List — evita estado duplicado.
6. **No es un channel nuevo ni se toca el dominio**: publisher + listener + registro
   local + catch-up, todo en infraestructura. Port, use case y dominio intactos.
7. Pendiente ortogonal: **heartbeat SSE** para sobrevivir a timeouts de ingress/LB.
8. Cada tecnología en su sitio: **Kafka ingiere, Redis difunde, Postgres recuerda.**
