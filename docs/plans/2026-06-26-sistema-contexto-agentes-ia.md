# Sistema de Contexto para Agentes de IA — Implementation Plan

> **Para agentes:** Trabajo de documentación/estructura, no de código. Usar `@arch21` para validar
> el contenido de `architecture.md` y `conventions.md`. No requiere `@dev-java` ni `@front-vue`.

**Goal:** Dotar al monorepo `arqui` de un sistema de contexto homogéneo para agentes de IA: un nivel
**producto** (cómo encajan los 4 proyectos) y un nivel **repo** (cómo es cada micro por dentro),
unificando las tres convenciones que hoy compiten y reutilizando el embrión ya existente en `arqui-user-ms`.

**Decisión arquitectónica de partida:** somos un **monorepo**, no 3 repos independientes. Por tanto
se **descarta** la maquinaria de la imagen de referencia (`repos/` gitignored + `clone-repos` en
runtime): resuelve un problema de multi-repo que aquí no existe y solo añade un punto de fallo
operativo. En monorepo, nivel producto y nivel repo conviven en el mismo árbol.

**Convención elegida:** `AGENTS.md` como ancla de **contenido** (estándar neutral: lo entienden
Claude Code, Cursor, Copilot) + el detalle en el `docs/` propio de cada micro. Se abandona
`.github/context/` como home del contexto (queda atado a Copilot).

**Puente de auto-carga (crítico — sin esto el sistema no se auto-activa en Claude Code):**
Claude Code **no** auto-carga `AGENTS.md`; su fichero de auto-inyección es `CLAUDE.md`. Por tanto se
crea **un único `CLAUDE.md` en la raíz** (Opción B: simple, menos granular) que apunta al router
(`AGENTS.md` / `docs/index.md`). Así el agente recibe el mapa en cada sesión con un coste fijo y
mínimo, y baja al detalle solo cuando la tarea lo exige. La variante granular (un `CLAUDE.md` por
micro, auto-carga por directorio) se deja documentada como **evolución futura**, no de salida:
añade mantenimiento y de momento no compensa para 4 proyectos.

> Nota: el repo ya tiene `.claude/CLAUDE.md` (persona ARCH-21 + subagentes). El `CLAUDE.md` raíz
> que se crea aquí es **complementario**: aquél define *quién* es el agente; éste define *dónde está
> el contexto del proyecto*. No se mezclan.

---

## 0. Contexto: de qué partimos (no es cero)

| Módulo | Documentación de agente hoy | Convención | Acción |
|---|---|---|---|
| `arqui-user-ms` | `.github/context/{project-overview,architecture-rules,active-decisions}.md` + `.github/prompts/` | Copilot | **Migrar** a `docs/` + `AGENTS.md` |
| `arqui-catalog-ms` | `catalog-doc/` (módulo Maven, AsciiDoc) | doc de producto | **Conservar** (es doc de usuario, no de agente); solo enlazar |
| `arqui-notification-ms` | `docs/sse-multipod-fanout.md` | suelto | **Absorber** en `architecture.md`/`observability.md` |
| `arqui-web` | `FRONTEND.md` + `README.md` | suelto | **Repartir** en `docs/overview.md` + `architecture.md` |

El fichero `active-decisions.md` de user-ms (JWT en claim `roles`, prefijo `ROLE_`, seguridad en
`infrastructure`…) es el modelo a replicar: captura contexto **no inferible del código**, que es
exactamente lo que un agente necesita y ningún `architecture.md` genérico aporta.

**Topología de comunicación confirmada (para el impact map):** híbrida.
- **Síncrono:** REST (web → micros) y gRPC (catalog expone gRPC en 9090).
- **Asíncrono:** eventos de dominio vía **Kafka** (evidencia: `NotificationSentEvent` en el dominio
  de notification + broker en `docker/docker-compose.yml`).

---

## 1. Estructura objetivo

### Nivel producto (se enriquece el `docs/` actual, no se reemplaza)

```
workspace_arqui_ia/
├── CLAUDE.md                    ← NUEVO · puente de auto-carga: Claude Code lo inyecta y enruta al AGENTS.md
├── AGENTS.md                    ← NUEVO · ancla raíz: enruta al agente, enlaza los 4 micros
├── docs/
│   ├── index.md                 ← NUEVO · router: "¿qué buscas? → ve a X"
│   ├── architecture.md          ← NUEVO · cómo interactúan los 4 (REST/gRPC + Kafka) + puertos
│   ├── conventions.md           ← NUEVO · reglas comunes + heterogeneidad explícita (Java 21/25, Boot 3/4)
│   ├── liquibase.md             ← YA EXISTE
│   ├── plans/                   ← YA EXISTE (este fichero vive aquí)
│   └── postman/                 ← YA EXISTE
```

### Nivel repo (mismo esqueleto en los 4, podado a lo aplicable)

```
arqui-<micro>/
├── AGENTS.md                    ← ancla fina: stack, módulos, "lee docs/ para el detalle"
└── docs/
    ├── overview.md              ← qué es, objetivo, módulos                 [SIEMPRE]
    ├── architecture.md          ← arquitectura interna + reglas por capa     [SIEMPRE]
    ├── decisions.md             ← decisiones activas (modelo user-ms)        [SIEMPRE]
    ├── dependencies.md          ← impact map: consume / expone (REST + eventos in/out) [SIEMPRE]
    ├── testing.md               ← tiers + comandos de ejecución              [SIEMPRE]
    ├── api-contracts.md         ← apunta al openapi.yaml / .proto, NO lo copia [si expone API]
    ├── domain-model.md          ← agregados, VOs, sealed states              [si dominio rico]
    └── observability.md         ← métricas, alarmas, trazas                  [si aplica]
```

### Aplicabilidad por módulo (no todos son iguales — la web rompe la simetría a propósito)

```
                  overview arch decisions deps testing api-contracts domain obs
catalog-ms           ✓      ✓      ✓       ✓     ✓     ✓ (REST+gRPC)   ✓    ✓
user-ms              ✓      ✓      ✓       ✓     ✓     ✓ (JWT/OpenAPI)  ✓    ·
notification-ms      ✓      ✓      ✓       ✓     ✓     ✓ (SSE/REST)     ~    ✓
web (Vue)            ✓      ✓      ~       ✓     ✓     · (consume API)   ·    ·
```

`web/dependencies.md` es el **inverso** del de los micros: documenta "qué endpoints de qué micro
consumo", no qué expone. No tiene `domain-model.md` ni expone contrato. Forzar la plantilla
homogénea ahí sería dogma.

---

## 2. Reglas de coste y anti-drift (no negociables)

Estas reglas son las que hacen que el sistema cumpla sus dos objetivos reales: **afinar mejor** y
**quemar menos tokens**. Sin ellas tienes documentación bonita que ni afina ni ahorra.

**Regla A — Un hecho, una sola fuente.**
- Lo común (qué micro usa Java 21/Boot 3 vs Java 25/Boot 4 y por qué, naming hexagonal, política
  liquibase, database-per-service) vive **solo** en `docs/conventions.md` del producto.
- Los micros lo **enlazan**, no lo copian.

**Regla B — El doc APUNTA al código, no lo COPIA.**
- `api-contracts.md` enlaza al `openapi.yaml` / `.proto` generado; **no pega** el contrato.
- `domain-model.md` enlaza a los records/sealed del dominio; no transcribe sus campos.
- Cualquier doc que necesite "copiar código para explicarse" es señal de que el código no se explica
  solo: se arregla el código (o un enlace a línea), no se duplica en markdown.
- **Por qué:** un contrato pegado driftea el día que cambia el `.yaml`; un enlace, nunca. Además el
  doc queda minúsculo → menos tokens al cargarlo.

**Regla C — Presupuesto de tokens por nivel (densidad sobre exhaustividad).**
El ahorro de tokens depende de que cada nivel sea barato de leer. Topes orientativos:

| Fichero | Tope | Función |
|---|---|---|
| `CLAUDE.md` raíz | ≤ 25 líneas | puente; solo enruta, no explica |
| `AGENTS.md` (raíz y por micro) | ≤ 40 líneas | router; tabla + reglas de oro |
| `docs/index.md` | ≤ 40 líneas | "¿qué buscas? → dónde" |
| `overview.md` | ≤ 60 líneas | qué es + módulos |
| resto de `docs/*.md` | ≤ 120 líneas | si crece más, falta poda o sobra copia de código |

Un `architecture.md` de 600 líneas mata el objetivo: el agente lo carga entero y quema lo que se
suponía que ahorraba. Si un doc no cabe en el tope, casi siempre es porque viola la Regla B.

---

## Chunk 1: Nivel producto

### Task 0: Puente de auto-carga `CLAUDE.md` raíz

> Va **primero**: sin él, Claude Code no inyecta el contexto y nada de lo demás se auto-activa.

**Archivos:** Crear `CLAUDE.md` (raíz del workspace)

- [x] **Step 1** — Contenido mínimo (≤ 25 líneas, solo enruta):

```markdown
# Contexto del proyecto — Monorepo `arqui`

Antes de actuar sobre cualquier tarea, carga el contexto que necesites desde el router.
**No leas todo:** baja solo al doc relevante para la tarea (ahorra tokens y mejora el foco).

## Punto de entrada
- [AGENTS.md](AGENTS.md) — mapa de los 4 proyectos y reglas de oro
- [docs/index.md](docs/index.md) — router de documentación ("¿qué buscas? → dónde está")

## Cómo navegar
1. Tarea cross-service (cómo hablan los micros) → [docs/architecture.md](docs/architecture.md)
2. Convención común (stack, naming, BD) → [docs/conventions.md](docs/conventions.md)
3. Tarea dentro de un micro → su `AGENTS.md` → su `docs/<lo-relevante>.md`

> El contexto detallado vive en el `docs/` de cada micro, no aquí. Este fichero solo enruta.
```

- [x] **Step 2** — Verificar que **no** colisiona ni duplica `.claude/CLAUDE.md` (persona ARCH-21):
      aquél es *quién* es el agente; éste es *dónde está el contexto*. Si hay solape, recortar este.

### Task 1: Ancla raíz `AGENTS.md`

**Archivos:** Crear `AGENTS.md` (raíz del workspace)

- [x] **Step 1** — Contenido base:

```markdown
# AGENTS.md — Monorepo `arqui`

Monorepo de referencia: 3 microservicios (hexagonal multi-módulo) + 1 frontend Vue.
Punto de entrada para agentes. Para el detalle de cada pieza, sigue los enlaces.

## Mapa de proyectos
| Proyecto | Qué es | Stack | Contexto de agente |
|---|---|---|---|
| arqui-catalog-ms | Datos de referencia (REST+gRPC) | Java 25 · Boot 4 | [AGENTS.md](arqui-catalog-ms/AGENTS.md) |
| arqui-user-ms | Usuarios, JWT, roles | Java 21 · Boot 3.5 | [AGENTS.md](arqui-user-ms/AGENTS.md) |
| arqui-notification-ms | Email/SMS/SSE, eventos Kafka | Java 25 · Boot 4 | [AGENTS.md](arqui-notification-ms/AGENTS.md) |
| arqui-web | Frontend SPA | Vue 3 · Vite | [AGENTS.md](arqui-web/AGENTS.md) |

## Contexto transversal
- [docs/index.md](docs/index.md) — router de documentación
- [docs/architecture.md](docs/architecture.md) — cómo interactúan los 4
- [docs/conventions.md](docs/conventions.md) — reglas que aplican a TODOS

## Reglas de oro
- Database-per-service (lógico en local: `userdb`, `catalogdb`, `notificationdb`).
- API-first: el contrato va primero; los controllers implementan interfaces generadas.
- Un hecho, una fuente: lo común vive en docs/conventions.md; los micros enlazan.
```

### Task 2: Router `docs/index.md`

**Archivos:** Crear `docs/index.md`

- [x] **Step 1** — Tabla "¿qué buscas? → dónde está": arranque local (→ README + start-all.sh),
      migraciones BD (→ liquibase.md), pruebas API (→ postman/), arquitectura cross-service
      (→ architecture.md), convenciones (→ conventions.md), contexto de un micro (→ su `AGENTS.md`).

### Task 3: `docs/architecture.md` (cross-service)

**Archivos:** Crear `docs/architecture.md`

- [x] **Step 1** — Diagrama ASCII de la topología híbrida. Esqueleto:

```
                         ┌──────────────┐
                         │   arqui-web  │  (Vue 3 SPA)
                         └──────┬───────┘
                  REST (JWT)    │
        ┌───────────────────────┼───────────────────────┐
        ▼                       ▼                        ▼
 ┌─────────────┐        ┌─────────────┐         ┌──────────────────┐
 │  user-ms    │        │ catalog-ms  │         │ notification-ms  │
 │  REST :8081 │        │ REST  :8080 │         │ REST/SSE  :8082  │
 │             │        │ gRPC  :9090 │         │                  │
 └──────┬──────┘        └─────────────┘         └────────▲─────────┘
        │ evento dominio (Kafka)                          │
        └──────────────── NotificationSentEvent ──────────┘
   userdb              catalogdb               notificationdb
   (database-per-service — sagrado)
```

- [x] **Step 2** — Secciones: (a) Comunicación síncrona REST/gRPC: quién llama a quién y para qué.
      (b) Comunicación asíncrona Kafka: tabla de eventos de dominio (productor → topic → consumidor).
      (c) Database-per-service. (d) Autenticación: JWT emitido por user-ms, validado por el resto.

### Task 4: `docs/conventions.md`

**Archivos:** Crear `docs/conventions.md`

- [x] **Step 1** — Documentar **la heterogeneidad de stack y su porqué** (esto es lo no-inferible):
      catalog/notification en Java 25/Boot 4, user en Java 21/Boot 3.5. Naming Ports & Adapters
      estricto. Patrón multi-módulo `domain→application→infrastructure→boot`. Política liquibase
      (enlaza a `liquibase.md`). Virtual Threads. Convención de paquetes `com.empresa`/`com.empresa`
      (verificar y unificar el criterio real en el código).

---

## Chunk 2: Piloto en `arqui-user-ms` (migración del embrión existente)

> Se hace user-ms primero porque ya tiene el contenido; es validación del patrón antes de replicar.

### Task 5: Crear `arqui-user-ms/AGENTS.md` y migrar contexto

**Archivos:**
- Crear: `arqui-user-ms/AGENTS.md`
- Crear: `arqui-user-ms/docs/overview.md`      (desde `.github/context/project-overview.md`)
- Crear: `arqui-user-ms/docs/architecture.md`  (desde `.github/context/architecture-rules.md`)
- Renombrar concepto: `arqui-user-ms/docs/decisions.md` (desde `.github/context/active-decisions.md`)
- Crear: `arqui-user-ms/docs/dependencies.md`, `testing.md`, `api-contracts.md`, `domain-model.md`

- [x] **Step 1** — `AGENTS.md` fino: stack (Java 21/Boot 3.5), 4 módulos Maven, enlace a `docs/`
      y a `docs/security_design.md` (que ya existe y se conserva).
- [x] **Step 2** — Mover contenido de `.github/context/*` a `docs/*` (Step de copia + adaptación,
      sin reescribir). `dependencies.md`: user-ms **produce** evento de usuario hacia Kafka (si
      aplica) y **no consume** de otros; expone REST `/auth/*`, `/users/*` con JWT.
- [x] **Step 3** — `api-contracts.md` apunta al `openapi.yaml` y a la interfaz generada `UsersApi`.
- [x] **Step 4** — Decidir destino de `.github/prompts/` (son prompts de Copilot, **no** contexto):
      se conservan donde están. Eliminar `.github/context/` solo tras verificar que el contenido
      está completo en `docs/`.
- [x] **Step 5 (gate)** — Validar con el usuario que el piloto convence antes de Chunk 3.

---

## Chunk 3: Replicar a los 3 módulos restantes

### Task 6: `arqui-catalog-ms`

**Archivos:** Crear `arqui-catalog-ms/AGENTS.md` + `arqui-catalog-ms/docs/{overview,architecture,decisions,dependencies,testing,api-contracts,domain-model,observability}.md`

- [x] **Step 1** — `api-contracts.md` cubre **REST + gRPC** (apunta al `.proto`). `dependencies.md`:
      catalog es proveedor de datos de referencia; lo consumen user/notification/web vía REST/gRPC.
      Conserva `catalog-doc/` (AsciiDoc) y solo lo enlaza desde `AGENTS.md`.
- [x] **Step 2** — `observability.md`: caché Redis, métricas de catálogo.

### Task 7: `arqui-notification-ms`

**Archivos:** Crear `arqui-notification-ms/AGENTS.md` + `docs/{overview,architecture,decisions,dependencies,testing,api-contracts,observability}.md`

- [x] **Step 1** — `dependencies.md`: **consume** eventos Kafka (`NotificationSentEvent` y otros);
      expone REST + **SSE**. Absorber `docs/sse-multipod-fanout.md` en `architecture.md`/`observability.md`.
- [x] **Step 2** — `api-contracts.md` documenta el canal SSE (no es OpenAPI clásico).

### Task 8: `arqui-web`

**Archivos:** Crear `arqui-web/AGENTS.md` + `docs/{overview,architecture,dependencies,testing}.md`

- [x] **Step 1** — Repartir `FRONTEND.md` en `overview.md` + `architecture.md` (módulos `cms` y
      `public` independientes con estilos propios, Pinia, Navigation Guards, JWT delegado a user-ms).
- [x] **Step 2** — `dependencies.md` **inverso**: qué endpoints de qué micro consume la web. Sin
      `domain-model.md` ni `api-contracts.md` (no expone contrato).

---

## Chunk 4: Cierre

- [x] **Step 1** — Actualizar el `README.md` raíz: la sección "Documentación" debe mencionar
      `AGENTS.md` y el patrón `docs/` por micro como convención oficial.
- [x] **Step 2** — Verificar la regla anti-drift: ningún dato común duplicado entre producto y repo.
- [x] **Step 3** — Eliminar `.github/context/` de user-ms (solo si Step de verificación OK).

---

## Definición de "hecho"

- Existe un único `CLAUDE.md` raíz (≤ 25 líneas) que Claude Code auto-carga y que enruta al router.
- Los 4 proyectos tienen `AGENTS.md` en su raíz que enruta a su `docs/`.
- `docs/` producto tiene `index.md`, `architecture.md`, `conventions.md` además de lo ya existente.
- El impact map (`dependencies.md`) refleja la topología híbrida REST/gRPC + Kafka real, no inventada.
- Una sola convención (`AGENTS.md` + `docs/`) en todo el monorepo; cero `repos/`/clone-repos.
- Se cumplen las Reglas A/B/C: ningún hecho común duplicado, ningún contrato/código pegado en un doc
  (solo enlaces), y todos los ficheros dentro de su tope de tokens.

## Lo que este plan deliberadamente NO hace

- **No** introduce repo PRODUCT ni clonado en runtime (somos monorepo).
- **No** crea ficheros "por si acaso": `domain-model.md`/`observability.md` solo donde aplican.
- **No** reescribe `catalog-doc/` (AsciiDoc) ni los prompts de Copilot: se conservan y se enlazan.
- **No** crea un `CLAUDE.md` por micro (Opción A): de salida solo el raíz (Opción B). La auto-carga
  granular por directorio queda como evolución futura si el monorepo crece.
- **No** pega contratos ni código en los docs (Regla B): siempre enlace al `.yaml`/`.proto`/línea.
- **No** toca código de los micros ni la web.
```