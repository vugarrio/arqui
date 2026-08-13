# QA de rendimiento y optimización — Plan de implementación

> **Para agentes:** Plan autosuficiente — decisiones cerradas por ARCH-21 (2026-08-13), el
> ejecutor aplica sin reabrir criterio. Usar `@qa` para los escenarios y el protocolo de
> medición, `@dev-backend-boot4` para cualquier cambio en micros Boot 4 derivado del Chunk 5
> y `@dev-java` si toca user-ms (Boot 3.5). El banco de pruebas vive en un **proyecto nuevo**
> `arqui-qa/`, no dentro de ningún micro.
>
> **Referencia obligada antes de escribir el primer script:** la documentación de la versión
> de k6 realmente instalada (`k6 version`). El nombre del output OTLP cambió entre versiones
> (`--out experimental-opentelemetry` → `--out opentelemetry`) y el módulo de tracing es
> experimental. **Verificar contra la doc de esa versión**, no asumir lo escrito aquí.

**Goal:** un banco de pruebas de carga reproducible que responda **una sola pregunta con
rigor** — *¿este cambio ha empeorado el rendimiento respecto a la última medición?* — y que,
cuando la respuesta sea sí, permita localizar el cuello de botella con las señales LGTM que
ya están desplegadas, en vez de adivinar.

**Criterio de hecho:** (1) `k6 run scenarios/01-catalog-read.js` produce un resumen JSON
comparable contra `baselines/`, y falla con exit code ≠ 0 si el p95 empeora más del margen
declarado; (2) el user journey completo (catálogo → ficha → carrito → checkout → pago) corre
en los cuatro perfiles `smoke`/`load`/`peak`/`stress`, y del último se documenta el punto de
ruptura **y la forma de la caída**; (3) el escenario de contención de stock ejecuta el perfil
`peak` contra el mismo producto sin producir un solo `500` ni sobreventa; (4) las peticiones
del run son localizables en Tempo y Loki por el `runId`; (5) el Chunk 5 cierra con **al menos
dos optimizaciones reales** documentadas con su medición antes/después, o con la conclusión
razonada de que el candidato no era un cuello de botella (un "no era esto" medido también es
entregable).

---

## Premisa que condiciona todo el plan

Los micros **corren en el host** (`start-all.sh` los arranca con Maven); solo la
infraestructura y el LGTM están contenerizados. El generador de carga, los 7 servicios,
Postgres, Kafka, Redis y Grafana comparten la **misma CPU del portátil**.

> **Matiz verificado el 2026-08-13** (a raíz de la pregunta del PO): el compose **sí** define
> `catalog-backend`, `user-backend` y `notification-backend`, con `mem_limit: 1g` cada uno.
> Pero (a) están tras perfiles de compose (`profiles: ["user", "all"]`) y `start-all.sh` hace
> `docker compose up -d` **sin `--profile`**, así que no se levantan; y (b) **gateway,
> product-ms, order-ms y billing-ms no tienen Dockerfile** — justo los cuatro del checkout.
> La premisa se mantiene, pero contenerizar es una opción abierta: ver la decisión 3.

**Recurso real disponible** (medido, no estimado): el Mac tiene **10 CPUs y 32 GB**, pero la
VM de Rancher Desktop donde vive todo Docker está configurada con **2 vCPU y 7,7 GB**. Este
número es la restricción dura del banco de pruebas y hay que comprobarlo antes de cada
campaña de medición (`docker info`), porque un cambio en las preferencias de Rancher invalida
en silencio todos los baselines anteriores.

Consecuencia, y hay que escribirla en el doc de resultados para que nadie la olvide:

| Tipo de prueba | Pregunta que responde | ¿Válida aquí? |
|---|---|---|
| Load / regresión | ¿Ha empeorado respecto a la medición anterior? | **Sí** — es el valor del banco |
| Stress / breakpoint | ¿Dónde rompe y **cómo** rompe: degrada o cae? | **Sí**, cualitativamente |
| Capacity planning | ¿Cuántos usuarios aguanta producción? | **No.** El generador compite por la CPU del SUT |

**Los números absolutos de este banco no son citables fuera de él; los deltas sí.** El coste
de no dejar esto por escrito es concreto: dentro de seis meses alguien cita "el checkout
aguanta 400 rps" en una reunión y ese número no significa nada.

De ahí se deriva la regla de umbrales del plan: el **gate** es relativo al baseline ("el p95
no empeora más de un X %"). Los umbrales absolutos de negocio (tipo "el pago responde en
menos de 2 s") sí existen y se declaran, pero como **SLO informativo**, no como veredicto —
ver decisión 12.

---

## Decisiones ya tomadas (NO reabrir)

1. **Herramienta: k6** (decisión del PO, 2026-08-13). Razones específicas de este repo:
   exporta métricas por OTLP al **mismo contenedor LGTM que ya existe** (el run y las trazas
   acaban en el mismo Grafana, correlacionables); binario Go, huella baja — crítico cuando
   generador y SUT comparten host; thresholds nativos con exit code ≠ 0, automatizable sin
   pegamento. **Coste asumido:** los escenarios son JavaScript, contexto distinto al resto del
   monorepo. Gatling (DSL Java, reutilizaría los DTOs de OpenAPI) se descartó por la huella
   de la JVM del generador en local.

2. **k6 nativo en el host, NO en el compose.** Los micros ya están en el host: meter k6 en
   Docker añade NAT y `host.docker.internal` sin ganar aislamiento real — sigue compartiendo
   la misma CPU. Instalación por `brew install k6`, documentada en el README del proyecto.

3. **Aislamiento de recursos en tres niveles; se adopta el A ahora y el B se aplaza**
   (revisada el 2026-08-13 tras verificar la VM de Rancher):

   | Nivel | Qué es | Coste | Qué aporta |
   |---|---|---|---|
   | **A — flags de JVM en el host** *(implementado: `./start-all.sh --perf`)* | `-XX:ActiveProcessorCount=N -Xms=-Xmx` por micro, más sampling 0.01 | Una función en el script | La JVM se **autoconfigura como en un pod**: `availableProcessors()`, hilos de GC, `ForkJoinPool`, pool de virtual threads |
   | **B — contenerizar con `cpus`/`mem_limit`** *(preparado: `./start-all.sh --docker`; falta subir la VM)* | 4 Dockerfiles + 4 servicios de compose (hechos) + ampliar la VM (pendiente) | Alto: rebuild por cambio, perfilado incómodo | Límite **real** por cgroup y reparto explícito entre servicios |
   | **C — no hacer nada** | Como está hoy | 0 | Nada: cada micro se cree dueño de 10 cores y 32 GB, config que no existe en ningún entorno real |

   **Por qué A y no B ahora:** contenerizar hoy **empeoraría** las medidas. Los micros usan
   los 10 cores del Mac; dentro de la VM de Rancher solo hay **2 vCPU** para todo Docker, así
   que meter ahí 7 micros más Postgres, Kafka y el LGTM haría que la VM fuera el cuello de
   botella absoluto — medirías Rancher, no tu código. B **solo se plantea después de subir la
   VM** (Preferencias de Rancher → Virtual Machine: 8 vCPU / 20 GB, dejando margen al host
   para k6), y aun así el reparto no da para todo: habría que contenerizar solo los servicios
   del escenario y apagar el resto.

   **Lo que A sí compra, y es el 80 % del beneficio:** hoy cada JVM se dimensiona para 10
   cores y 32 GB. Con `ActiveProcessorCount` la JVM se configura como lo haría con el límite
   de un pod, que es lo que de verdad cambia la *forma* de la degradación — y lo que hace que
   el experimento de virtual threads (candidato 3 del Chunk 5) signifique algo. Lo que A **no**
   da es un límite real de CPU: si el proceso quiere más, se lo lleva. Por eso A no sustituye
   al protocolo, lo complementa.

   **En el host, `-XX:MaxRAMPercentage` NO sirve** (comprobado al implementar A): el
   porcentaje se aplica sobre el límite del contenedor, y sin cgroup ese límite es la RAM
   física — el 75 % de 32 GB. Por eso el modo `--perf` usa `-Xmx` explícito, y son los
   **Dockerfiles** (nivel B) los que usan `MaxRAMPercentage=75`, donde sí significa algo.
   Los cinco Dockerfiles del repo ya lo fijan, así que el error clásico del heap al 25 %
   no aplica aquí.

   **Efecto medido de `ActiveProcessorCount` (verificado con `-XX:+PrintFlagsFinal`):** con
   `=1`, la ergonomía de la JVM pasa de G1 a **SerialGC**. Es fiel a lo que haría un pod con
   `limits.cpu: 1`, pero hay que tenerlo presente al leer un resultado: comparar un run de 1
   cpu contra uno de 2 compara **dos recolectores distintos**, no dos versiones del código.

4. **La comparabilidad se consigue por protocolo, no por cgroups.** Con el nivel A no hay
   límite duro de CPU, así que el sustituto es un **protocolo de ejecución escrito y
   respetado** (Task 2): misma máquina, sin otras aplicaciones abiertas, servicios recién
   arrancados, warm-up obligatorio, 3 repeticiones, y `docker info` comprobado. Un run que no
   siga el protocolo no entra en `baselines/`.

5. **Warm-up obligatorio en todos los escenarios.** Es la JVM: los primeros 30-60 s son el
   JIT compilando, no el código en régimen. Se implementa como una fase `constant-vus` de
   baja carga cuyas métricas se descartan (`startTime` en el escenario real). Sin esto se
   mide ruido y las comparaciones no valen nada.

6. **Sampling de trazas reducido durante los runs de carga.** Los micros están hoy a
   `probability: 1.0` (decisión 6 del [plan de observabilidad](2026-07-12-observabilidad-lgtm.md),
   correcta para demo). Con 50 VUs sostenidos eso satura el exportador y **el LGTM pasa a ser
   el cuello de botella: medirías al observador, no al sistema.** Se resuelve con un perfil
   `perf` que baja el sampling (arranque con `-Dmanagement.tracing.sampling.probability=0.01`),
   más un run de **diagnóstico a baja carga con 1.0** cuando haga falta el waterfall completo.
   Esta asimetría es deliberada: carga y diagnóstico son dos runs distintos con dos objetivos
   distintos.

7. **Correlación run ↔ señales por `runId`.** Todo request de k6 lleva la cabecera
   `X-Perf-Run: <runId>` (timestamp + commit corto). Permite aislar en Loki los logs de ese
   run concreto. Si el módulo de tracing de k6 de la versión instalada genera `traceparent`
   W3C, se activa **solo en el run de diagnóstico** (decisión 6): el gateway lo propaga y se
   obtiene el waterfall de una petición de carga real en Tempo.

8. **Los datos de prueba se preparan por API, no por SQL.** El `setup()` de k6 crea productos
   por product-ms, los publica y da entrada de stock por `POST /api/stock/{productId}/receipts`.
   Es más lento que un `INSERT` masivo, y ese es el coste que se acepta: sembrar por SQL salta
   las invariantes del dominio y acaba midiendo estados que el sistema real no puede producir
   (stock sin movimientos, réplica de producto desincronizada). **Excepción admitida:** los
   usuarios de carga, que sí pueden ir por seed de Liquibase con contexto `perf` si el registro
   por API resulta ser el cuello del setup.

9. **El token JWT se obtiene una vez por VU en `setup()`, no por iteración.** user-ms usa
   bcrypt: loguear en cada iteración haría que el hash dominara la CPU y estarías midiendo el
   coste del login, no el del escenario. El login solo se mide en un escenario dedicado a él.

10. **Nada de gate bloqueante en CI hasta el Chunk 6, y condicionado.** Las pruebas de carga en
   máquinas compartidas son ruidosas; un gate ruidoso se desactiva "temporalmente" en dos
   semanas y no vuelve. Primero se mide la **varianza** (Task 4); solo un escenario con
   coeficiente de variación bajo se puede usar como gate.

11. **catalog-ms queda fuera** ([D-6](../technical-debt.md#d-6--catalog-ms-fuera-de-la-plataforma-común)):
    es externo, sin observabilidad, y ningún flujo interno lo consume. Cargarlo mediría un
    servicio que no controlamos y sin señales con las que diagnosticar.

12. **Dos capas de umbrales, con papeles distintos** (2026-08-13, a raíz de la revisión del PO):

    | Capa | Ejemplo | Papel aquí | Papel en entorno dedicado |
    |---|---|---|---|
    | **SLO de negocio** (absoluto) | `p95 del pago < 2 s`, `tasa de error < 1 %` | **Informativo**: se declara y se reporta, no tumba el run | **Gate**: es el objetivo real de producto |
    | **Regresión** (relativo al baseline) | `p95 ≤ baseline × 1,2` | **Gate**: es lo único fiable en este entorno | Complementario |

    El motivo de no usar el SLO absoluto como gate en local es el de siempre: si el p95 del
    pago se pasa de 2 s en un portátil que además corre Grafana, Kafka y el generador de
    carga, **no sabes si el problema es tu código o tu máquina** — y un gate que no distingue
    eso enseña a ignorar los fallos. La tasa de error sí es la excepción parcial: un 1 % de
    `5xx` es un bug con independencia de la máquina, así que **esa** sí va como gate (ya está
    en los escenarios como `http_req_failed`). Los SLO absolutos se escriben una sola vez en
    `lib/slo.js` y se reportan siempre: el día que exista un entorno dedicado, cambian de
    columna sin reescribir un escenario.

13. **Escalado progresivo con perfiles nombrados, no con números sueltos.** Cuatro perfiles
    reutilizables en `lib/profiles.js` — `smoke` (1-2 VUs, valida que el script funciona),
    `load` (tráfico normal, el que va a `baselines/`), `peak` (el pico esperado tipo Black
    Friday) y `stress` (rampa hasta romper). Un escenario declara qué perfil usa; no
    hardcodea VUs. Sin esto, cada script acaba con su propio número mágico y los resultados
    dejan de ser comparables entre escenarios.

---

## El bucle: qué distingue esto de "tirar carga"

```mermaid
flowchart LR
    A["Baseline<br/>versionado en git"] --> B["Run k6<br/>warm-up + carga"]
    B --> C{"¿Regresión<br/>vs baseline?"}
    C -->|no| A
    C -->|sí| D["Localizar:<br/>waterfall Tempo +<br/>métricas Prometheus"]
    D --> E["Hipótesis escrita<br/>ANTES del fix"]
    E --> F["Perfilar<br/>async-profiler / JFR"]
    F --> G["UN solo cambio"]
    G --> H["Re-medir"]
    H -->|mejora| I["Nuevo baseline<br/>+ entrada en performance.md"]
    H -->|no mejora| E
```

Reglas del bucle, no negociables:

- **Un cambio por iteración.** Dos cambios y no sabes cuál funcionó — ni si uno tapó al otro.
- **La hipótesis se escribe antes del fix.** Si no sabes decir *por qué* crees que el tiempo
  está ahí, no estás optimizando: estás probando cosas.
- **Datos deterministas.** Mismo seed, mismo volumen de tablas. Un run contra 100 pedidos y
  otro contra 100.000 no son comparables aunque el script sea idéntico.

Las señales que ya están puestas y que aquí se ganan el sueldo:
`http_server_requests_seconds` por endpoint, `hikaricp_connections_pending` y
`hikaricp_connections_timeout` (el `HIKARI_CONN_TIMEOUT` bajó a 5 s en el commit `21331ad`:
bajo carga eso convierte saturación en errores rápidos, y hay que **verlo con datos**),
`spring_kafka_listener_*` + consumer lag, y el waterfall de Tempo para ver *dónde* se van
los milisegundos.

---

## Estructura del proyecto

```
arqui-qa/
├── AGENTS.md                  ← contexto de agente, igual que el resto de proyectos
├── README.md                  ← instalación de k6, cómo se lanza un run, protocolo
├── lib/
│   ├── auth.js                ← login → JWT, cacheado por VU
│   ├── data.js                ← setup por API: productos, publicación, stock
│   ├── run.js                 ← runId, cabecera X-Perf-Run, handleSummary
│   ├── profiles.js            ← smoke / load / peak / stress (decisión 13)
│   ├── slo.js                 ← umbrales ABSOLUTOS de negocio, informativos (decisión 12)
│   └── thresholds.js          ← lee baselines/ y calcula el gate RELATIVO
├── scenarios/
│   ├── 01-catalog-read.js
│   ├── 02-checkout.js         ← user journey completo, incluida la búsqueda
│   ├── 03-stock-contention.js ← el patrón "flash sale" de Black Friday
│   ├── 04-async-lag.js
│   ├── 06-gateway-overhead.js
│   ├── 07-traffic-mix.js      ← mezcla realista: muchos navegan, pocos compran
│   └── 08-payment-degraded.js ← la pasarela lenta, no caída
├── baselines/<fecha>-<commit>.json   ← COMMITEADOS: son la referencia
├── results/                   ← .gitignore: salida cruda de cada run
├── dashboards/grafana-k6.json
└── docs/performance.md        ← resultados, hallazgos y decisiones de optimización
```

`baselines/` commiteado es lo que convierte esto en QA y no en un juguete: sin referencia
versionada, "ha empeorado" es una opinión.

---

## Chunk 1 — Andamiaje y primer escenario

### Task 1: Esqueleto de `arqui-qa/` + README

- Crear el árbol de arriba. `arqui-qa` **no** es un módulo Maven: no se compila, no se
  despliega, no entra en el agregador.
- README con: `brew install k6`, precondición (`./start-all.sh` levantado y sano), cómo se
  lanza un run, dónde queda la salida.
- `lib/run.js`: genera `runId` = `<ISO-8601-compacto>-<git rev-parse --short HEAD>`, expone
  el header `X-Perf-Run` y un `handleSummary` que escribe `results/<runId>.json`.

### Task 2: El protocolo de medición (documento, no código)

En `docs/performance.md`, sección **Protocolo** — es la parte del plan que más se olvida y la
que más invalida resultados:

1. Servicios recién arrancados con **`./start-all.sh --perf`**, infra Docker arriba, **sin
   navegador con la web abierta ni IDE compilando**.
2. Modo `perf` confirmado: el script imprime el tamaño de pod de cada micro al arrancar, y
   se puede verificar en caliente con `ps -ax -o command | grep ActiveProcessorCount`.
3. `docker info` comprobado y anotado: si las vCPU o la RAM de la VM de Rancher han cambiado,
   los baselines anteriores **no son comparables** y hay que rehacerlos.
4. Warm-up de 45 s descartado.
5. **Tres ejecuciones** del mismo escenario; se reporta la mediana y la dispersión.
6. Se anota el commit, la fecha y cualquier desviación del protocolo. Un run desviado se
   marca como tal y **no entra en `baselines/`**.

**El modo `perf` YA ESTÁ IMPLEMENTADO** (2026-08-13) en `start-all.sh`: `perf_size()` define
el tamaño de pod de cada micro y `perf_mvn_opts()` lo inyecta con
`-Dspring-boot.run.jvmArguments`. No sirve `MAVEN_OPTS`: `spring-boot:run` forkea la
aplicación, así que esas opciones se quedan en el proceso de Maven y no llegan a la JVM que
se mide. Tamaños de partida:

| Micro | cpus | heap |
|---|---|---|
| order-ms | 2 | 1024m |
| gateway | 2 | 512m |
| product-ms | 2 | 768m |
| catalog-ms | 1 | 768m |
| user-ms · notification-ms · billing-ms | 1 | 512m |

**Verificado en vivo** con `-XX:+PrintFlagsFinal`: los flags llegan al proceso hijo
(`ActiveProcessorCount = 1 {command line}`, `MaxHeapSize = InitialHeapSize = 536870912`) y la
JVM cambia de recolector por ergonomía (`UseSerialGC = true`), que es justo el efecto que se
buscaba.

El número de `ActiveProcessorCount` se elige por el tamaño de pod que se pretende emular y
**se anota en el baseline**: cambiarlo invalida las comparaciones igual que cambiar la VM.

### Task 3: Escenario 1 — lectura de catálogo (el control)

`GET /api/products/published` por el gateway (público, sin JWT). Es el escenario **control**:
gateway + HTTP + JDBC, sin dominio rico ni escrituras.

> Empezar por aquí y no por el checkout no es timidez: **si tu control tiene ruido, todo lo
> demás es humo.** Hasta que el escenario 1 sea estable, ningún otro resultado es interpretable.

### Task 4: Primer baseline + medición de varianza

- Ejecutar el escenario 1 **tres veces sobre el mismo commit**, sin tocar nada entre runs.
- Calcular el coeficiente de variación del p95 entre las tres.
- **Criterio:** CV ≤ 10 % → el escenario sirve como referencia y su primer run pasa a
  `baselines/`. CV > 10 % → el banco no es fiable todavía: investigar la fuente de ruido
  (¿Spotlight indexando? ¿el LGTM? ¿otro proceso?) antes de escribir un escenario más.
- El margen del umbral relativo sale de aquí: si el ruido es del 8 %, un umbral del 10 % es
  un generador de falsos positivos. Regla práctica: **margen = máx(20 %, 2 × CV)**.

### Task 5: Salida OTLP a Grafana + dashboard

- Configurar la salida de métricas de k6 hacia el endpoint OTLP del LGTM (`localhost:4318`),
  **verificando el nombre del flag en la versión instalada** (nota de cabecera).
- `dashboards/grafana-k6.json`: rps, p95, tasa de error del run, junto a las métricas del SUT
  (Hikari, listeners de Kafka). El valor está en **ver ambas cosas en la misma pantalla**:
  el p95 subiendo a la vez que `hikaricp_connections_pending` es un diagnóstico, no una
  coincidencia.

---

## Chunk 2 — El flujo de negocio real

### Task 6: `lib/auth.js` y `lib/data.js`

- `auth.js`: `POST /api/auth/login` en `setup()`, token por VU (decisión 9).
- `data.js`: crea N productos publicados con stock por API (decisión 8); devuelve sus ids al
  `setup()`. Idempotente: un segundo run no debe duplicar el catálogo.

### Task 7: Escenario 2 — el user journey completo

**Nada de pegarle solo a un endpoint.** La ruta crítica entera por el gateway, con pausas
(`sleep`) entre pasos que imiten el tiempo de lectura de una persona real — sin ellas
generas un patrón de tráfico que ningún usuario produce y saturas de forma artificial:

1. `GET /api/products/published` — listado / búsqueda del producto
2. `GET /api/products/published/{idOrSku}` — ficha
3. `POST /api/cart/items` — añadir al carrito
4. `GET /api/cart` — revisar el carrito
5. `POST /api/orders` — checkout
6. `POST /api/orders/{id}/payments` — pagar

Cruza Redis (carrito), `orderdb`, optimistic locking, réplica local de producto y, si
aplica, cupones. Cada paso se etiqueta (`tags: { step: 'checkout' }`) para poder mirar el
p95 **por paso**: el agregado del journey esconde exactamente el dato que buscas.

**Verificar antes de escribir el script** dónde termina el flujo síncrono: la confirmación
del cobro llega por el callback del banco mock (`POST /api/payments/bank-callback`, HMAC),
así que el tiempo hasta `PAID` **no es latencia HTTP** — es asíncrona y se mide en el
escenario 4. Que el script no la contabilice como si fuera del checkout.

### Task 8: Las dos capas de umbrales y los perfiles de carga

`lib/thresholds.js` lee el baseline vigente en `init` y calcula el gate con el margen de la
Task 4. `lib/slo.js` declara los objetivos absolutos de negocio, marcados como
`abortOnFail: false` para que **informen sin tumbar el run** (decisión 12). `lib/profiles.js`
aporta las etapas (decisión 13). Forma que debe tener un escenario:

```javascript
import { profile } from '../lib/profiles.js';
import { relativeP95 } from '../lib/thresholds.js';
import { slo } from '../lib/slo.js';

export const options = {
  scenarios: profile(__ENV.PROFILE || 'load'),   // smoke | load | peak | stress
  thresholds: {
    // GATE: regresión contra el baseline (lo único fiable en este entorno)
    'http_req_duration{step:checkout}': [relativeP95('02-checkout', 'checkout')],
    // GATE: los errores son bug, no ruido de máquina
    'http_req_failed': ['rate<0.01'],
    // INFORMATIVO: SLO de negocio; en entorno dedicado pasa a ser gate
    'http_req_duration{step:payment}': [slo('p(95)<2000')],
  },
};
```

El p95 se evalúa **por paso** (`{step:payment}`), no sobre el journey entero: un p95 agregado
mezcla el listado de catálogo con el pago y no responde a ninguna pregunta útil.

---

## Chunk 3 — Corrección bajo carga (el escenario que nadie escribe)

### Task 9: Escenario 3 — contención de stock (el patrón "flash sale")

Perfil `peak` haciendo checkout **contra el mismo producto**, con stock finito conocido. Es
literalmente el patrón de una oferta relámpago de Black Friday: mucha gente peleando por
pocas unidades del mismo SKU. La carga repartida entre 1.000 productos no estresa nada
interesante; concentrada en uno, saca a la luz el locking, el pool y la réplica local.

Lo que lo distingue de una prueba de carga normal: **el criterio de éxito no es la latencia,
es la corrección**.

```javascript
// 201 (ganó la carrera) y 409/422 InsufficientStock (perdió limpiamente)
// son AMBOS resultados correctos. Lo que NO puede pasar:
//   - un 500 por conflicto de lock (el perdedor debe recibir un error de negocio)
//   - stock final negativo o pedidos pagados por encima del stock inicial
check(res, { 'sin error de infraestructura': (r) => r.status !== 500 },
      { type: 'no_oversell' });
```

- `teardown()`: consultar `GET /api/stock/{productId}` y comprobar que
  `stock_inicial − pedidos_creados == stock_final`, y que nunca es negativo.
- Threshold `'checks{type:no_oversell}': ['rate==1.0']` — cero tolerancia.

Esto es la versión con carga real de `StockInvariantConcurrencyIT` (deuda D-3, cerrada). El
IT demuestra que la invariante se sostiene con concurrencia controlada; este escenario la
somete a contención sostenida con el stack completo por medio.

### Task 10: Escalado progresivo hasta el punto de ruptura

La escalera completa sobre los escenarios 2 y 3, en este orden y sin saltarse peldaños:

```mermaid
flowchart LR
    S["smoke<br/>1-2 VUs"] --> L["load<br/>tráfico normal<br/>→ baselines/"]
    L --> P["peak<br/>pico esperado<br/>(Black Friday)"]
    P --> B["stress<br/>rampa hasta romper"]
    B --> R["Punto de ruptura<br/>+ FORMA de la caída"]
```

Cada peldaño responde a algo distinto: `smoke` valida que el script no miente, `load` fija la
referencia, `peak` contesta "¿aguantamos el pico previsto?" y `stress` contesta "¿cuánto
margen queda por encima?".

Del `stress` no interesa el número mágico de VUs — interesa **cómo** rompe: ¿la latencia sube
de forma suave, o aparecen `hikaricp_connections_timeout` y todo se desploma a la vez? Un
sistema que degrada gradualmente y uno que cae por un acantilado se operan de forma muy
distinta: el primero te da tiempo a reaccionar, el segundo exige un límite duro (rate limit
en el gateway) puesto **antes** del acantilado. Documentar la forma de la curva, no solo el
número.

> Recordatorio de la premisa: el punto de ruptura medido aquí es el de **este portátil**.
> Sirve para comparar (antes/después de una optimización) y para conocer la *forma* del
> fallo. No es la capacidad de producción.

---

## Chunk 4 — Lo asíncrono, el edge y el tráfico real

### Task 11: Escenario 4 — latencia de negocio punta a punta

El p95 HTTP **no ve** la parte que más nota el usuario. Medir con `Trend` propios:

| Métrica | Desde | Hasta |
|---|---|---|
| `biz_paid_to_invoice` | callback de pago OK | la factura responde en `GET /api/invoices` |
| `biz_paid_to_notification` | callback de pago OK | el email/SSE sale de notification-ms |

Implementación: polling con backoff desde k6, registrando el tiempo hasta la primera
respuesta útil. Recordatorio operativo ya conocido: la factura llega por Kafka, **hay que
reintentar el 404** — eso no es un fallo, es el patrón.

**Hallazgo esperado, y el motivo real de este escenario:** el relay del outbox es
`@Scheduled`, así que impone un **suelo de latencia fijo** independiente de la carga.
Cuantificarlo (y contrastarlo con el `fixedDelay` configurado) es un resultado por sí mismo:
convierte una constante de configuración en un número de experiencia de usuario.

### Task 12: Escenario 6 — coste del gateway

El mismo endpoint del escenario 1, atacado **en el mismo run** a `:8080` (gateway) y a `:8085`
(product-ms directo). La diferencia de p95 es el overhead real del edge SCG reactivo, medido
en vez de supuesto. Es el único escenario cuyo resultado absoluto sí es interpretable, porque
es una **diferencia** dentro de la misma ejecución.

### Task 13: Escenario 7 — mezcla de tráfico realista

Los escenarios 1-3 son puros a propósito (aíslan una variable). Este es el opuesto: **el
tráfico tal y como llega de verdad**, porque los cuellos de botella aparecen en la mezcla, no
en el aislamiento — la caché de catálogo compite con las escrituras de pedidos por el mismo
pool, y eso no se ve en ningún escenario puro.

Proporciones de partida (ajustables cuando haya datos reales de la web):

| Perfil de usuario | Peso | Qué hace |
|---|---|---|
| Navegante | 70 % | Listado + varias fichas de producto, sin carrito |
| Indeciso | 20 % | Llega a añadir al carrito y abandona |
| Comprador | 10 % | Journey completo hasta el pago |

Se implementa con executors concurrentes de k6 (uno por perfil, con sus VUs proporcionales).
Métrica que solo da este escenario: **cómo cambia el p95 del checkout cuando compite con el
tráfico de navegación**, comparado con el checkout aislado del escenario 2.

### Task 14: Escenario 8 — la pasarela de pago degradada

El punto que casi nadie prueba y el que más veces tumba una tienda en Black Friday: la
pasarela externa **no se cae, se pone lenta**. Una pasarela caída falla rápido y el sistema
lo gestiona; una que tarda 8 s deja hilos y conexiones ocupados y **arrastra al resto del
servicio** — el catálogo deja de responder por culpa del pago.

- Aquí el papel de pasarela lo hace el **banco mock** (ACL de order-ms, callback
  `POST /api/payments/bank-callback`). Se le inyecta latencia artificial vía configuración
  o un proxy intermedio (verificar cuál de las dos vías es viable sin tocar el código de
  producción; preferible la configuración).
- Lo que se observa: ¿hay timeout configurado en el cliente saliente? ¿el pool de Hikari
  aguanta o se agota mientras se espera? ¿siguen respondiendo los endpoints que **no** tocan
  el pago?
- **Criterio real:** que la degradación quede **contenida en el pago**. Si el escenario 1
  (catálogo) también se degrada durante este run, hay acoplamiento de recursos y eso es un
  hallazgo de arquitectura, no de rendimiento — con nombre propio: falta un bulkhead.
- Nunca se carga la pasarela real de un tercero: cuesta dinero y te bloquean la cuenta. Este
  escenario es la razón por la que el banco mock, que hoy parece un juguete de demo, es en
  realidad infraestructura de pruebas.

---

## Chunk 5 — La ronda de optimización (el entregable de verdad)

> Un banco de pruebas sin una decisión tomada con sus datos es infraestructura muerta. Este
> chunk es la razón por la que existen los cuatro anteriores.

### Task 15: Candidatos, con hipótesis escrita antes de tocar nada

Para **cada** candidato: hipótesis → medición → un cambio → re-medición → veredicto en
`docs/performance.md`. Un "no era esto" medido es un resultado válido y **se documenta igual**:
evita que alguien vuelva a intentarlo dentro de un año.

| # | Candidato | Hipótesis a validar | Señal que la confirma o la tumba |
|---|---|---|---|
| 1 | Suelo del relay `@Scheduled` del outbox | El `fixedDelay` domina la latencia pago→factura | `biz_paid_to_invoice` vs el valor configurado |
| 2 | Dimensionado de Hikari frente al timeout de 5 s | Bajo carga el pool satura y devuelve errores rápidos en vez de encolar | `hikaricp_connections_pending` / `_timeout` durante el breakpoint |
| 3 | **Virtual threads** (`spring.threads.virtual.enabled`, Boot 4 / Java 25) | El throughput de los escenarios I/O-bound mejora sin tocar código | Escenarios 1 y 2, mismo commit, flag on/off |
| 4 | Índices de `orderdb` | Hay full scans en el listado de pedidos y en el backoffice | `pg_stat_statements` + spans JDBC en Tempo |
| 5 | Timeout y aislamiento del cliente del banco | Una pasarela lenta agota recursos compartidos y degrada endpoints ajenos al pago | Escenario 8: ¿se degrada también el escenario 1 durante el run? |

El candidato 3 es exactamente el tipo de experimento que justifica montar todo esto: es una
decisión que hoy solo se puede defender con opiniones de blog, y aquí pasa a defenderse con
dos runs del mismo commit.

### Task 16: Perfilado cuando la métrica no basta

Cuando Prometheus y Tempo digan *dónde* pero no *por qué*: async-profiler adjunto al PID del
micro en el host, o JFR (`-XX:StartFlightRecording`). Regla: **nunca perfilar durante un run
de baseline** — el profiler es carga, y contamina la medida que ibas a comparar. Perfilado y
medición son runs distintos.

---

## Chunk 6 — Documentación y cierre

### Task 17: Documentación transversal

- `docs/performance.md`: protocolo, escenarios, resultados, hallazgos de optimización.
- Fila en [docs/index.md](../index.md): *"Rendimiento: cómo se mide, qué escenarios hay,
  resultados y optimizaciones"*.
- Fila en [AGENTS.md](../../AGENTS.md) — mapa de proyectos: `arqui-qa` (banco de carga, no se
  despliega).
- `arqui-qa/AGENTS.md` con el contexto mínimo para que un agente ejecute un run sin leer nada
  más.

### Task 18 (condicional): SSE y automatización

- **Escenario 5 (SSE sostenido en notification-ms)**: perfil de recurso distinto —
  conexiones abiertas, hilos, heap, no throughput. k6 **no soporta SSE de serie**: exige la
  extensión `xk6-sse` y compilar un binario propio. Ese coste solo se paga si el push web
  entra en el alcance de rendimiento; alternativa barata: un cliente Node/Java que abra N
  conexiones y mida memoria y latencia del heartbeat.
- **Gate nightly**: solo para los escenarios cuyo CV lo permita (decisión 10). Si en la Task 4
  ningún escenario baja del 10 %, esta tarea **no se ejecuta** y se anota el motivo.

### Task 19 (condicional): nivel B — contenerizar los micros con límites

**El andamiaje ya está hecho** (2026-08-13): los 4 Dockerfiles que faltaban (gateway,
product-ms, order-ms, billing-ms), los 4 servicios en el compose bajo el perfil `micros` con
`cpus`/`mem_limit`, y `./start-all.sh --docker` para construir y levantar. Reparto vigente:

| Servicio | cpus | mem_limit | Por qué |
|---|---|---|---|
| order-ms | 2 | 1536m | El corazón del checkout: stock, locking, outbox, consumer |
| product-ms | 2 | 1g | Lecturas de catálogo, el escenario control |
| gateway | 2 | 768m | Reactivo: poca memoria, pero atraviesa todo el tráfico |
| billing-ms | 1 | 768m | Consumidor de `OrderPaid`, trabajo a ráfagas |
| user · notification · catalog | 1 | 1g | Participan de forma puntual en los flujos medidos |

**Lo que queda pendiente, y es bloqueante:** subir la VM de Rancher a 8 vCPU / 20 GB (hoy 2
vCPU / 7,7 GB). Con la asignación actual los contenedores arrancan, pero lo que se mide es la
VM saturada. El propio `--docker` lo comprueba y se niega a seguir por debajo de 6 vCPU.

Decisión operativa que sigue abierta: **el LGTM consume de la misma VM**. Durante los runs de
carga, o se le da cuota explícita, o se saca de la VM — con sampling 0,01 su coste baja, pero
no es cero. Y `cpus` son límites, no reservas: apagar los micros que no participen en el
escenario es parte del protocolo, no una optimización opcional.

**Lo que este nivel compra y el A no:** un límite real, así que la contención de CPU entre
servicios se comporta como en un clúster (un micro que se dispara no roba a los demás), y el
reparto pasa a ser una variable que puedes mover en un experimento. Sigue **sin** darte
cifras de producción — la premisa del plan no cambia.

**Hallazgos al preparar este modo** (cosas que estaban rotas y no lo sabíamos):

- **`-Djarmode=layertools` ya no existe en Boot 4.1** (deprecado en 3.3, eliminado en 4.0):
  falla con `Unsupported jarmode 'layertools'`. El reemplazo es `-Djarmode=tools ... extract
  --layers`, y su salida es distinta — el jar queda en `application/` con `Class-Path`
  relativo a `lib/`, así que se arranca con `java -jar app.jar`, **no** con `JarLauncher`.
  El Dockerfile de notification-ms (Boot 4.1) llevaba tiempo sin poder construirse por esto;
  el de catalog-ms sigue funcionando porque va por Boot 4.0.6, donde solo está deprecado.
- **`LIQUIBASE_CONTEXTS` no es la variable correcta**: Liquibase la rechaza con un warning
  (`invalid Community LIQUIBASE_* environment variables`). La que Spring aplica es
  `SPRING_LIQUIBASE_CONTEXTS`. Y no es cosmético: **sin `contexts=local`, order-ms se queda
  sin los tipos de IVA** (changeset `0012-tax-rate-seed-local`) y el checkout no puede
  calcular totales. Verificado: con `cloud` el arranque reporta `Filtered out: 1`.
- **El servicio `notification-backend` del compose llevaba desde la fase 3 sin poder
  arrancar**: su perfil `cloud` exige `KAFKA_BROKERS`, `REDIS_HOST`, `USER_MS_URL` y las
  credenciales de la cuenta de servicio, y ninguna estaba declarada.
- **billing-ms no arrancaba, ni en nativo ni en contenedor — CORREGIDO el 2026-08-13**: el pin
  de `protobuf-java` a 4.28.2 (commit `33a4dfa`, puesto para silenciar el warning de
  `sun.misc.Unsafe` en Java 25+) chocaba con el gencode 4.34.0 de
  `opentelemetry-proto:1.10.0-alpha` →
  `ProtobufRuntimeVersionException: runtime version cannot be older than the linked gencode`.
  La premisa del pin era la contraria de la real: quien dejó de usar `Unsafe` son las
  versiones **nuevas** de protobuf. Retirado el override en `arqui-billing-ms/pom.xml` y en
  `arqui-platform-bom` (manda el 4.34.2 del BOM de Boot). Verificado: billing-ms arranca en
  3,4 s, `/actuator/health` UP, `OtlpMeterRegistry` publicando métricas — **y sin ningún
  warning de `Unsafe`**, que era lo que el pin pretendía evitar.

---

## Fuera de alcance (documentado, no implementado)

- **Capacity planning y cifras de producción.** No se pueden obtener en este entorno
  (premisa del plan). Si algún día hacen falta: entorno dedicado, generador en máquina
  separada, y estos mismos escenarios reutilizables tal cual.
- **Gate bloqueante en PR.** Como pronto, nightly (Task 18), y solo con varianza demostrada.
- **catalog-ms** (decisión 11, [D-6](../technical-debt.md#d-6--catalog-ms-fuera-de-la-plataforma-común)).
- **Pruebas de resiliencia / chaos** (matar un micro bajo carga, particiones de Kafka). Es
  otra disciplina con otro instrumental; que este banco exista lo hace más fácil después,
  pero no lo incluye.
- **Frontend performance** (Lighthouse, Core Web Vitals de arqui-web). Otro banco, otras
  herramientas.
