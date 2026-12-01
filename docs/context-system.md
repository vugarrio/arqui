# Cómo está organizado el contexto para IA en `arqui`

Este documento explica el sistema de contexto implementado para que los agentes de IA (Claude
Code y similares) trabajen en este monorepo con mejor criterio y menor consumo de tokens.
Es la explicación narrativa; el detalle normativo vive en [conventions.md](conventions.md) y el
histórico de la decisión en [plans/2026-06-26-sistema-contexto-agentes-ia.md](plans/2026-06-26-sistema-contexto-agentes-ia.md).

## El diagrama

![Sistema de contexto para IA — 5 niveles](assets/sistema-contexto-ia.svg)

## Por qué está en niveles

El diseño resuelve dos objetivos que tiran en direcciones distintas: que la IA **afine mejor**
(tenga el contexto correcto para no proponer cosas ya descartadas o inventar infraestructura
que no existe) y que **queme menos tokens** (no cargue de más). La forma de conseguir ambos a
la vez es no tratar el contexto como un único documento gigante, sino como capas que se leen
solo cuando la tarea las necesita.

### Nivel 1 — coste fijo, se inyecta en cada sesión

Tres ficheros `CLAUDE.md` que Claude Code auto-carga siempre, sin que el agente los pida:

| Fichero | Qué define | Tope |
|---|---|---|
| `~/.claude/CLAUDE.md` | Preferencias globales del usuario (idioma, estilo) | — |
| `.claude/CLAUDE.md` | La persona ARCH-21: quién es el agente, cómo razona | — |
| `CLAUDE.md` (raíz del workspace) | Puente: dónde está el contexto del proyecto | ≤ 25 líneas |

El tercero es el que se añadió con este sistema. Es deliberadamente mínimo — solo enlaza a
`AGENTS.md` y a `docs/index.md` — porque **todo lo que se inyecta aquí se paga en cada sesión,
la use la tarea o no**. Es el único sitio del sistema donde el coste no es opcional, así que es
el que más se poda.

### Nivel 2 — enrutado, ≤ 40 líneas por salto

- **`AGENTS.md`** (raíz) — mapa de los proyectos del monorepo (6 microservicios + gateway, el
  frontend React y la plataforma compartida) con su stack y un enlace a su contexto interno,
  más las "reglas de oro" que aplican a todos (database-per-service, API-first).
- **`docs/index.md`** — router en formato "¿qué buscas? → dónde está": arranque local, migraciones,
  pruebas de API, arquitectura cross-service, convenciones, contexto de un micro concreto.

Estos ficheros no explican nada por sí mismos: son índices. Su función es que el agente sepa
**a qué fichero saltar a continuación** sin tener que adivinarlo ni leer el repo entero.

### Nivel 3 — nivel producto, se lee solo el documento que la tarea pide

Documentación transversal a todos los proyectos, cada fichero con un tope de ≤ 120 líneas:

- **`docs/architecture.md`** — topología real del sistema: qué habla con qué (REST/gRPC/Kafka),
  qué está implementado por fases y qué sigue solo diseñado (hoy, la masterdata de catalog-ms).
- **`docs/conventions.md`** — lo común a todos los proyectos: por qué hay heterogeneidad de
  stack (Java 21/Boot 3.5 en user-ms vs Java 25/Boot 4 en catalog y notification), naming
  Ports & Adapters, patrón multi-módulo, Virtual Threads.
- **`docs/liquibase.md`**, **`docs/postman/`** — ya existían; ahora están enlazados desde el router.

Una tarea que toca a un solo micro no necesita cargar nada de este nivel. Una tarea cross-service
(p. ej. "¿por qué el frontend no puede llamar a notification-ms?") sí, y solo el fichero relevante.

### Nivel 4 — nivel repo, solo el proyecto afectado

Cada proyecto (`arqui-user-ms`, `arqui-catalog-ms`, `arqui-notification-ms`, `arqui-product-ms`,
`arqui-order-ms`, `arqui-billing-ms`, `arqui-gateway` y `arqui-web`) tiene su propio `AGENTS.md`
que enruta a un conjunto de fichas temáticas en su `docs/`, con el mismo tope de 120 líneas cada
una:

`overview` · `architecture` · `decisions` · `dependencies` · `testing` · `api-contracts` ·
`domain-model` · `observability`

No todas las fichas existen en todos los proyectos — solo las que aplican (`arqui-web`, por
ejemplo, no tiene `domain-model.md` porque no expone dominio, y su `dependencies.md` es el
**inverso**: documenta qué consume, no qué expone). La ficha con más impacto en el criterio del
agente es `decisions.md`: captura las decisiones **no inferibles del código** — el claim JWT se
llama `roles`, las authorities llevan prefijo `ROLE_`, notification-ms usa Lombok mientras que
user-ms no, el SSE de notification-ms reparte los avisos entre pods con Redis Pub/Sub
(`notification.web.fanout=redis`, conmutable a `local`) y al reconectar reenvía las no leídas
desde Postgres, no desde Redis. Sin este fichero, un agente
puede proponer con total lógica algo que el equipo ya descartó explícitamente.

Los subagentes especializados (`arch21`, `dev-java`, `dev-backend-boot4`, `react-expert`, `qa`, etc.)
leen este mismo árbol de documentación: la inversión en los niveles 1 a 4 mejora también su
trabajo, no solo el de la conversación principal.

### Nivel 5 — capacidades, cuerpo bajo demanda (pero descripción siempre cargada)

Esta capa no es conocimiento sobre el proyecto, sino **procedimiento y ejecución**:

- **`.claude/agents/`** (7 subagentes: `analyst`, `arch21`, `dev-java`, `dev-backend-boot4`,
  `api-designer`, `react-expert`, `qa`) — cada uno arranca con su propia ventana de contexto,
  así que una investigación larga de `arch21` no consume tokens de la conversación principal.
  El frontend Vue (`front-vue`) se retiró junto con `arqui-web-vue` (legado, ver más abajo); el
  agente Java 25/Boot 4 quedó unificado en `dev-backend-boot4`.
- **`.claude/skills/`** (10 skills de proyecto) — el **cuerpo** de cada skill se carga solo al
  invocarse (`arch-review`, `decision-tree`, `gen-domain`, `kafka-curso`, etc.). Las skills de
  metodología genérica (TDD, debugging sistemático, planes) viven en `~/.claude/skills/` a nivel
  de usuario porque aplican a cualquier proyecto, no solo a este monorepo.

Matiz importante para el presupuesto: la **descripción** de cada skill y de cada subagente sí
viaja en el prompt de sistema de **todas** las sesiones (es lo que permite al agente saber que
existen). Cada skill instalada tiene por tanto un coste fijo pequeño pero permanente: la poda
de skills que no aportan es una optimización de coste fijo, igual que podar el `CLAUDE.md` raíz.

## Las reglas que hacen que esto no se pudra (anti-drift)

El sistema solo cumple sus dos objetivos si se mantiene disciplinado. Tres reglas no negociables:

1. **Un hecho, una sola fuente.** Lo común (versiones de stack, naming, política de BD) vive
   solo en `docs/conventions.md`; los micros lo enlazan, nunca lo copian.
2. **El doc apunta al código, no lo copia.** `api-contracts.md` enlaza al `openapi.yaml`/`.proto`
   real; `domain-model.md` enlaza a las clases. Un contrato pegado en markdown driftea el día
   que cambia el `.yaml`; un enlace, nunca.
3. **Presupuesto de tokens por nivel.** Los topes de la tabla siguiente no son estéticos: si un
   fichero los rompe, casi siempre significa que violó la regla 2 (copió código en vez de
   enlazarlo).

| Fichero | Tope |
|---|---|
| `CLAUDE.md` raíz | ≤ 25 líneas |
| `AGENTS.md` (raíz y por proyecto) | ≤ 40 líneas |
| `docs/index.md` | ≤ 40 líneas |
| `overview.md` | ≤ 60 líneas |
| Resto de fichas `docs/*.md` | ≤ 120 líneas |

## Estado real vs. diseño (por qué esto importa)

Un principio transversal en todo el sistema: documentar lo que **es**, no lo que se planeó.
Ejemplos concretos ya aplicados:

- Kafka dejó de estar "diseñado, no implementado": hoy hay Outbox + relay en `product-ms` y
  `order-ms`, y consumidores en `notification-ms` y `billing-ms`. `architecture.md` refleja el
  estado real por fases, no la intención original.
- El frontend documentado es el React actual (`arqui-web`), no el Vue con el que arrancó el
  proyecto (`arqui-web-vue`, marcado como legado en retirada).
- El gap de JWT en catalog-ms y notification-ms se cerró en la fase 6: ambos validan token
  —notification-ms vía `arqui-security-starter`, catalog-ms con su propio `SecurityConfig`—.
  Lo que sigue abierto es que catalog-ms no ha adoptado el starter, que es deuda distinta.

Si un agente confía en esta documentación, no debe encontrarse con una sorpresa al leer el
código real. Eso es lo que separa a este sistema de un `README.md` bonito que nadie actualiza.
