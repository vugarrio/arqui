# Arqui — Monorepo de microservicios

Tienda online con **5 microservicios y un API gateway**, arquitectura hexagonal en cada
servicio y comunicación por eventos con Kafka. Está diseñada para picos tipo Black Friday
(miles de pedidos por hora) bajo la premisa de un equipo por dominio, y la compra funciona
de principio a fin: checkout, pago, `OrderPaid`, email, aviso en tiempo real y factura en PDF.

**Stack:** Java 21/25 · Spring Boot 3/4 · Kafka · PostgreSQL · Redis · React 19.

## Estructura

| Directorio | Descripción | Stack |
|---|---|---|
| `arqui-gateway/` | Punto único de entrada `/api/**` — Spring Cloud Gateway (reactivo), CORS, JWT en el edge, tracing | Java 25 · Boot 4.1 |
| `arqui-user-ms/` | Gestión de usuarios, roles y autenticación JWT | Java 21 · Boot 3.5 |
| `arqui-notification-ms/` | Notificaciones por email, SMS y **push web en tiempo real (SSE multi-pod)** | Java 25 · Boot 4 |
| `arqui-product-ms/` | Ficha de producto y precio — fuente de verdad de la tienda | Java 25 · Boot 4.1 |
| `arqui-order-ms/` | Carrito, checkout, pedidos, stock/reservas, cupones, backoffice admin, pago con banco mock | Java 25 · Boot 4.1 |
| `arqui-billing-ms/` | Facturación: factura simplificada inmutable desde `OrderPaid`, PDF bajo demanda | Java 25 · Boot 4.1 |
| `arqui-platform/` | Plataforma compartida (librería, no se despliega): BOM + `arqui-security-starter` | Java 25 · Boot 4.1 |
| `arqui-web/` | Frontend (React 19 + Vite + TanStack Router + shadcn/ui) | Node |
| `docker/` | Entorno local unificado (compose con profiles) | — |
| `docs/` | Documentación transversal del workspace | — |

Cada micro sigue el patrón multi-módulo Maven: `domain` (Java puro) → `application` → `infrastructure` → `bootstrap`.

## Arquitectura

Estado tras **fase 6**.
La compra completa funciona punta a punta: checkout en order-ms → `OrderPaid` por Kafka →
notification-ms (email + push web SSE) y billing-ms (factura + PDF); el envío desde el CMS
publica `OrderShipped`/`OrderDelivered` y llega como toast a la web sin recargar. **Todo el
tráfico de arqui-web pasa por el gateway** (cutover cerrado en fase 1). El detalle vive en
[docs/architecture.md](docs/architecture.md) y las premisas que justifican el diseño en
[docs/design-drivers.md](docs/design-drivers.md).

![Arquitectura de arqui: arqui-web entra por el gateway, que enruta a los cinco micros; product-ms y order-ms publican en Kafka con outbox, y order-ms, notification-ms y billing-ms consumen; order-ms usa Redis y el banco mock, notification-ms Redis Pub/Sub y SMTP; cada micro tiene su BD en PostgreSQL y todos exportan trazas, logs y métricas a otel-lgtm](docs/assets/arquitectura.svg)

<sub>Diagrama generado por [`scripts/gen-arquitectura-svg.py`](scripts/gen-arquitectura-svg.py): si cambia la arquitectura, edita el script y regenera el SVG. Detalle de rutas y eventos en [docs/architecture.md](docs/architecture.md).</sub>

Reglas clave: solo user-ms emite tokens (RS256; los demás validan contra su JWKS — el gateway
valida en el edge pero cada micro re-valida), cero llamadas síncronas entre micros en el
checkout (el stock es transacción local de order-ms), pagos es un **módulo** de order-ms con
frontera vigilada por ArchUnit (no un micro: sus disparadores de extracción están escritos en
[docs/architecture.md](docs/architecture.md)), y la masterdata (réplicas locales en product-ms
y order-ms) nunca está en un camino crítico.

## Documentación

**Convención oficial del monorepo:** cada proyecto tiene un `AGENTS.md` en su raíz (ancla de
contexto para agentes de IA y punto de entrada humano) que enruta a su `docs/` propio. El nivel
producto vive en `AGENTS.md` (raíz) + `docs/`; el `CLAUDE.md` raíz es solo el puente de
auto-carga para Claude Code.

- [AGENTS.md](AGENTS.md) — mapa de los proyectos del monorepo y reglas de oro del producto.
- [docs/index.md](docs/index.md) — router: "¿qué buscas? → dónde está".
- [docs/architecture.md](docs/architecture.md) — topología real (puertos, REST/gRPC, estado de Kafka).
- [docs/conventions.md](docs/conventions.md) — convenciones comunes a todos los proyectos.
- [docs/observability.md](docs/observability.md) — las 3 señales a Grafana/Loki/Tempo/Prometheus: cómo instrumentar un micro, toggles por perfil y gotchas.
- [arqui-platform/README.md](arqui-platform/README.md) — BOM + `arqui-security-starter`: cómo lo adopta un micro (fase 6).
- `docs/liquibase.md` — cómo funcionan las migraciones de BD: configuración por micro, ejecución y recetario de cambios.
- `docs/plans/` — planes de implementación que afectan a varios proyectos o al workspace.
- `docs/postman/` — colección Postman del sistema (`ARQUI`) + environment local. Importar ambos en Postman para probar las APIs.
- La documentación **específica de un micro vive con el micro** (`<micro>/AGENTS.md` + `<micro>/docs/`), para que viaje con él si algún día se extrae a su propio repo. Ejemplo: [arqui-user-ms/docs/](arqui-user-ms/docs/) (diseño de seguridad, guidelines hexagonales, planes propios).
- `scripts/check-mermaid.py` — valida los diagramas Mermaid de todos los `.md` antes de commitear (un diagrama roto no falla el build: se descubre al abrir el fichero). Convención y reglas en [docs/conventions.md](docs/conventions.md#otras-convenciones-transversales).

## Arranque rápido para desarrollo: `start-all.sh` (recomendado)

Un solo comando arranca todo el entorno de desarrollo con los micros y la web
**en nativo** (sin contenedores) y la infraestructura en Docker:

```bash
./start-all.sh
```

Qué hace, en orden:

1. **Infraestructura**: levanta postgres, redis, mailpit, kafka y kafka-ui con
   Docker Compose (idempotente: si ya están, no hace nada) y espera a que
   PostgreSQL responda.
2. **Builds**: instala primero `arqui-platform` (BOM + `arqui-security-starter` de la fase 6 —
   los micros Boot 4 dependen de sus artefactos) y después compila gateway y
   los micros con su JDK correcto (notification, product, order,
   billing y gateway con Java 25; user con Java 21), más `npm install` si
   falta. Los quality gates (SpotBugs, Checkstyle...) se saltan — eso es
   trabajo del CI. Si un build falla, muestra el error y para.
3. **Una ventana de Terminal, una pestaña por servicio**: gateway, user,
   notification, product, order, billing, web y cms corren cada uno en su propia
   pestaña de la misma ventana, con los logs en vivo. **Ctrl+C en una pestaña
   cancela solo ese servicio.** Cada log se duplica en `.logs/`.
4. **Verificación de arranque**: comprueba los puertos antes de lanzar (si uno
   está ocupado, dice qué proceso lo ocupa y el `kill` exacto para liberarlo) y
   espera al health de cada servicio. Si alguno falla, extrae del log la causa
   raíz (puerto en uso, `APPLICATION FAILED TO START`, error de npm...).
5. **Navegador**: abre la web y los Swagger de los micros que arrancaron bien.

```
  ✓ user-ms listo           http://localhost:8081/swagger-ui/index.html
  ✓ gateway listo           http://localhost:8080/actuator/health
  ✓ notification-ms listo   http://localhost:8082/swagger-ui/index.html
  ✓ product-ms listo        http://localhost:8085/swagger-ui/index.html
  ✓ order-ms listo          http://localhost:8084/swagger-ui/index.html
  ✓ billing-ms listo        http://localhost:8086/swagger-ui/index.html
  ✓ web listo               http://localhost:5174
  ✓ cms listo               http://localhost:5175
```

> Requisitos: macOS (usa Terminal.app vía AppleScript — la primera ejecución
> pide permiso de automatización; para agrupar los servicios en pestañas de una
> sola ventana necesita además permiso de **Accesibilidad** para Terminal, que
> macOS pide la primera vez. Si se deniega, el script avisa y cae a una ventana
> por servicio), Docker arrancado, y los JDK Temurin 21 y 25
> en `/Library/Java/JavaVirtualMachines/`.

Para **parar un servicio**: Ctrl+C en su pestaña. Para parar la infraestructura:
`cd docker && docker compose down`.

## Arranque alternativo: todo en contenedores

Todo el entorno también puede ir containerizado desde el compose de [`docker/`](docker/docker-compose.yml):

```bash
cd docker

# Día a día: solo infraestructura (los micros se lanzan desde el IDE/Maven)
docker compose up -d

# Infra + un micro concreto containerizado
docker compose --profile user up -d
docker compose --profile notification up -d

# Los seis micros containerizados (gateway, user, notification, product, order, billing)
docker compose --profile all up -d

# Reset total (borra volúmenes; las BDs se re-inicializan)
docker compose down -v
```

> **Requisito para los profiles de backends:** los Dockerfiles copian el JAR
> desde `target/`, así que antes compila el micro correspondiente:
> `mvn clean package -DskipTests`
>
> Lo más cómodo es `./start-all.sh --docker`: compila los seis y levanta el perfil `micros`
> (con límites de cpu/memoria como en un pod).

La infraestructura levanta **un solo PostgreSQL** con una base de datos lógica
por micro (`userdb`, `notificationdb`, `productdb`, `orderdb`,
`billingdb`) — *database per service* se mantiene a nivel lógico en local.

### Credenciales (entorno local)

Usuario único de BD para las cinco bases lógicas — credenciales de desarrollo,
no usar en cloud/producción:

| Recurso | Usuario | Password |
|---|---|---|
| PostgreSQL (`userdb`, `notificationdb`, `productdb`, `orderdb`, `billingdb`) | `arqui_owner` | `arqui_password` |
| pgAdmin (http://localhost:5050) | `admin@admin.com` | `admin` |

Para conectar pgAdmin a PostgreSQL: nuevo servidor → Host `postgres` (o
`localhost` si pgAdmin corre fuera de Docker), Port `5432`, Database `userdb`,
Username/Password como arriba.

> **Si ya tenías el volumen de Postgres creado antes de `productdb`/`orderdb`/`billingdb`**
> (init solo corre en el primer arranque del volumen): créalas a mano con
> `docker exec arqui_postgres psql -U arqui_owner -d postgres -c "CREATE DATABASE productdb WITH OWNER = arqui_owner ENCODING = 'UTF8';"`
> y lo mismo con `orderdb` y `billingdb` — o `docker compose down -v` para un
> reset total (borra todos los datos).

### Usuarios de la aplicación (seed)

Cargados por `data-postgres.sql` en `userdb` — para login en la web
(http://localhost:5174) o en `POST /auth/login` (user-ms, puerto 8081):

| Usuario | Contraseña | Rol |
|---|---|---|
| `admin@empresa.com` | `Admin1234!` | `ROLE_ADMIN` |
| `user@empresa.com` | `User1234!` | `ROLE_USER` |

Más detalle en [arqui-user-ms/docs/security_design.md](arqui-user-ms/docs/security_design.md).

## Puertos y herramientas

| Servicio | Puerto | Acceso |
|---|---|---|
| PostgreSQL 16 | 5432 | `arqui_owner` / `arqui_password` |
| pgAdmin | 5050 | http://localhost:5050 — `admin@admin.com` / `admin` |
| Redis (carrito de order, Pub/Sub del push web) | 6379 | — |
| Mailpit (SMTP dev) | 1025 / 8025 | UI: http://localhost:8025 |
| Kafka (KRaft) | 9092 | interno entre contenedores: `kafka:29092` |
| kafka-ui | 8090 | http://localhost:8090 |
| otel-lgtm (Grafana + Loki + Tempo + Prometheus) | 3000 · 4317/4318 (OTLP) | http://localhost:3000 — ver [docs/observability.md](docs/observability.md) |
| gateway (`/api/**`) | 8080 | http://localhost:8080/actuator/health |
| user | 8081 | http://localhost:8081/swagger-ui/index.html |
| notification | 8082 | http://localhost:8082/swagger-ui/index.html |
| product | 8085 | http://localhost:8085/swagger-ui/index.html |
| order | 8084 | http://localhost:8084/swagger-ui/index.html |
| billing | 8086 | http://localhost:8086/swagger-ui/index.html |
| web (Vite) | 5174 | http://localhost:5174 |
| cms (Vite) | 5175 | http://localhost:5175 |

El detalle completo de cada modo de ejecución, variables de entorno y
comportamiento en el primer arranque está comentado en el propio
[`docker/docker-compose.yml`](docker/docker-compose.yml).

## Frontend (suelto, sin el resto)

```bash
cd arqui-web
npm install
npm run dev        # http://localhost:5174
```

Stack: React 19 · TanStack Router (file-based) · TanStack Query · shadcn/ui · Tailwind CSS v4 · Zustand · TypeScript · Vitest.

## Contexto de producto para agentes de IA

El repo incluye un sistema equivalente a un *product context*: un conjunto de documentos
estructurados que describen el producto y que un agente de IA lee antes de trabajar. Así conoce
la arquitectura, las convenciones y las decisiones ya tomadas sin leer todo el repositorio, y no
propone algo que el equipo ya descartó.

Está organizado en **5 niveles**. Cada nivel se carga solo cuando la tarea lo necesita, lo que
mejora el criterio del agente y reduce el consumo de tokens.

![Sistema de contexto para IA en cinco niveles: auto-carga, enrutado, producto, proyecto y capacidades](docs/assets/sistema-contexto-ia.svg)

| Nivel | Qué aporta | Ficheros | Cuándo se carga | Tope |
|---|---|---|---|---|
| 1. Auto-carga | Idioma y estilo, la persona del agente (ARCH-21) y dónde está el contexto | `CLAUDE.md` raíz, `.claude/CLAUDE.md` (y el `~/.claude/CLAUDE.md` personal) | Siempre, en cada sesión | 25 líneas el raíz |
| 2. Enrutado | Mapa de proyectos, reglas de oro y «¿qué buscas? → dónde está» | [`AGENTS.md`](AGENTS.md), [`docs/index.md`](docs/index.md) | Al empezar una tarea | 40 líneas |
| 3. Producto | Lo transversal: arquitectura, convenciones, drivers de diseño, mensajería, seguridad, observabilidad, deuda técnica | `docs/*.md` | Solo el documento que pide la tarea | 120 líneas |
| 4. Proyecto | Lo propio de cada micro: fichas temáticas (`overview`, `architecture`, `decisions`, `dependencies`, `testing`…) o `analysis` + `design` en los micros de la tienda | `AGENTS.md` y `docs/` de cada micro | Solo el micro afectado | 40 / 120 líneas |
| 5. Capacidades | Procedimiento y ejecución: 7 subagentes por rol y 10 skills de proyecto | `.claude/agents/`, `.claude/skills/` | La descripción, siempre; el cuerpo, al invocarse | — |

Lo que más aporta son las **decisiones que no se deducen del código** —el nombre del claim de
roles en el JWT, dónde se permite Lombok y dónde no—, que viven en el `decisions.md` o el
`design.md` de cada micro.

**Cómo lo recorre un agente:** los `CLAUDE.md` se cargan solos y solo le dicen dónde mirar;
`AGENTS.md` y `docs/index.md` le indican a qué documento saltar; para una tarea entre servicios
lee el documento transversal (por ejemplo `architecture.md`) y, para una tarea dentro de un micro,
su `AGENTS.md` y la ficha concreta. Si necesita un procedimiento, invoca un subagente o una skill,
que leen el mismo árbol de contexto.

**Reglas para que no se desactualice:**

- **Un hecho, una sola fuente.** Lo común vive en [`docs/conventions.md`](docs/conventions.md); los micros lo enlazan, no lo copian.
- **El documento apunta al código, no lo copia.** Los contratos se enlazan al `openapi.yaml` real.
- **Límite de líneas por nivel.** Superarlo suele indicar que se ha copiado código en lugar de enlazarlo.
- **Se documenta lo que es, no lo que se planeó.** Si un documento contradice al código, gana el código y se corrige el documento.

A diferencia de un *product context* de negocio, no incluye usuarios objetivo, KPIs ni roadmap:
se centra en la parte técnica y en las decisiones. La visión de producto más cercana está en
[`docs/design-drivers.md`](docs/design-drivers.md), y el detalle del sistema, en
[`docs/context-system.md`](docs/context-system.md).

## Licencia

[MIT](LICENSE) © 2026 Vicente Ugarrio.
