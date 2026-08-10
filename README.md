# Arqui — Monorepo de microservicios

Workspace de referencia con arquitectura hexagonal multi-módulo (Java 21/25 + Spring Boot 3/4) y frontend React 19.

## Estructura

| Directorio | Descripción | Stack |
|---|---|---|
| `arqui-gateway/` | Punto único de entrada `/api/**` — Spring Cloud Gateway (reactivo), CORS, JWT en el edge, tracing | Java 25 · Boot 4.1 |
| `arqui-catalog-ms/` | Catálogo de datos de referencia (países, provincias, localidades...) — REST + gRPC | Java 25 · Boot 4 |
| `arqui-user-ms/` | Gestión de usuarios, roles y autenticación JWT | Java 21 · Boot 3.5 |
| `arqui-notification-ms/` | Notificaciones por email, SMS y **push web en tiempo real (SSE multi-pod)** | Java 25 · Boot 4 |
| `arqui-product-ms/` | Ficha de producto y precio — fuente de verdad de la tienda | Java 25 · Boot 4.1 |
| `arqui-order-ms/` | Carrito, checkout, pedidos, stock/reservas, cupones, backoffice admin, pago con banco mock | Java 25 · Boot 4.1 |
| `arqui-billing-ms/` | Facturación: factura simplificada inmutable desde `OrderPaid`, PDF bajo demanda | Java 25 · Boot 4.1 |
| `arqui-platform/` | Plataforma compartida (librería, no se despliega): BOM + `arqui-security-starter` | Java 25 · Boot 4.1 |
| `arqui-web/` | Frontend (React 19 + Vite + TanStack Router + shadcn/ui) | Node |
| `arqui-web-vue/` | Frontend legado (Vue 3 + PrimeVue) — reemplazado por `arqui-web/` | Node |
| `docker/` | Entorno local unificado (compose con profiles) | — |
| `docs/` | Documentación transversal del workspace | — |

Cada micro sigue el patrón multi-módulo Maven: `domain` (Java puro) → `application` → `infrastructure` → `bootstrap`.

## Arquitectura

Estado tras **fase 6** (trazo continuo = operativo, punteado = diseñado pero sin cablear).
La compra completa funciona punta a punta: checkout en order-ms → `OrderPaid` por Kafka →
notification-ms (email + push web SSE) y billing-ms (factura + PDF); el envío desde el CMS
publica `OrderShipped`/`OrderDelivered` y llega como toast a la web sin recargar. **Todo el
tráfico de arqui-web pasa por el gateway** (cutover cerrado en fase 1); solo el legado
`arqui-web-vue` sigue atacando a user-ms en directo. Lo único que sigue punteado es la
masterdata de catalog-ms, que aún no publica eventos. El detalle vive en
[docs/architecture.md](docs/architecture.md) y las premisas que justifican el diseño en
[docs/design-drivers.md](docs/design-drivers.md).

```mermaid
flowchart TB
    classDef disenado stroke-dasharray: 5 5

    subgraph FRONT["arqui-web (React)"]
        WEB["web · tienda :5174"]
        CMS["cms · gestión :5175"]
    end

    subgraph HOY["Operativo hoy"]
        GW["gateway :8080 — punto único /api/**<br/>SCG reactivo · JWT edge · X-Trace-Id"]
        USER["user-ms :8081<br/>emite JWT RS256 · publica JWKS"]
        CAT["catalog-ms :8083<br/>masterdata · resource server"]
        NOTIF["notification-ms :8082<br/>emails · push web SSE · resource server"]
        PROD["product-ms :8085<br/>fichas y precios · productdb · outbox"]
        ORDER["order-ms :8084<br/>carrito · pedidos · stock · cupones · módulo payment · orderdb"]
        BILL["billing-ms :8086<br/>factura inmutable desde OrderPaid · PDF · billingdb"]
        PAY(["banco (mock) — adapter del módulo payment,<br/>callback asíncrono HMAC"])
        KAFKA(["Kafka :9092 — bus de eventos<br/>product-ms y order-ms publican · order-ms, notification-ms y billing-ms consumen"])
        REDIS(["Redis :6379 — carrito y<br/>Pub/Sub del push web (SSE multi-pod)"])
    end

    WEB & CMS -->|"REST + JWT · todo por el gateway"| GW
    GW -->|"/api/auth · /api/users · /api/roles"| USER
    GW -->|"/api/catalog"| CAT
    GW -->|"/api/notifications · SSE"| NOTIF
    GW -->|"/api/products"| PROD
    GW -->|"/api/cart · /api/orders · /api/stock · /api/coupons · /api/payments · /api/admin"| ORDER
    GW -->|"/api/invoices"| BILL
    CAT -.->|"eventos masterdata — no implementado"| KAFKA
    PROD -->|"ProductPublished · PriceChanged · outbox"| KAFKA
    ORDER -->|"OrderPaid v2 · OrderExpired · OrderShipped · OrderDelivered · outbox"| KAFKA
    KAFKA -->|"OrderPaid · OrderShipped · OrderDelivered"| NOTIF
    KAFKA -->|"OrderPaid → factura"| BILL
    KAFKA -->|"Product* (idempotente + DLQ)"| ORDER
    ORDER --> PAY
    ORDER --> REDIS
    NOTIF -->|"push SSE a la web"| REDIS

    class CAT disenado
```

Reglas clave: solo user-ms emite tokens (RS256; los demás validan contra su JWKS — el gateway
valida en el edge pero cada micro re-valida), cero llamadas síncronas entre micros en el
checkout (el stock es transacción local de order-ms), pagos es un **módulo** de order-ms con
frontera vigilada por ArchUnit (no un micro: sus disparadores de extracción están escritos en
[docs/architecture.md](docs/architecture.md)), y catalog-ms (masterdata) nunca está en un
camino crítico — hoy además catalog-ms aún no publica esos eventos (marcado punteado arriba).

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
   los micros con su JDK correcto (catalog, notification, product, order,
   billing y gateway con Java 25; user con Java 21), más `npm install` si
   falta. Los quality gates (SpotBugs, Checkstyle...) se saltan — eso es
   trabajo del CI. Si un build falla, muestra el error y para.
3. **Una ventana de Terminal, una pestaña por servicio**: gateway, catalog, user,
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
  ✓ catalog-ms listo        http://localhost:8083/api/v1/openapi/ui.html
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
docker compose --profile catalog up -d
docker compose --profile user up -d
docker compose --profile notification up -d

# Todos los micros que tienen imagen (catalog, user y notification)
docker compose --profile all up -d

# Reset total (borra volúmenes; las BDs se re-inicializan)
docker compose down -v
```

> **Requisito para los profiles de backends:** los Dockerfiles copian el JAR
> desde `target/`, así que antes compila el micro correspondiente:
> `mvn clean package -DskipTests`
>
> **Solo catalog-ms, user-ms y notification-ms tienen imagen en el compose.** Gateway,
> product-ms, order-ms y billing-ms se arrancan en nativo (`start-all.sh` o el IDE): para una
> demo punta a punta usa `./start-all.sh`, no `--profile all`.

La infraestructura levanta **un solo PostgreSQL** con una base de datos lógica
por micro (`userdb`, `notificationdb`, `catalogdb`, `productdb`, `orderdb`,
`billingdb`) — *database per service* se mantiene a nivel lógico en local.

### Credenciales (entorno local)

Usuario único de BD para las seis bases lógicas — credenciales de desarrollo,
no usar en cloud/producción:

| Recurso | Usuario | Password |
|---|---|---|
| PostgreSQL (`userdb`, `catalogdb`, `notificationdb`, `productdb`, `orderdb`, `billingdb`) | `arqui_owner` | `arqui_password` |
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
| Redis (caché de catalog, carrito de order, Pub/Sub del push web) | 6379 | — |
| Mailpit (SMTP dev) | 1025 / 8025 | UI: http://localhost:8025 |
| Kafka (KRaft) | 9092 | interno entre contenedores: `kafka:29092` |
| kafka-ui | 8090 | http://localhost:8090 |
| otel-lgtm (Grafana + Loki + Tempo + Prometheus) | 3000 · 4317/4318 (OTLP) | http://localhost:3000 — ver [docs/observability.md](docs/observability.md) |
| gateway (`/api/**`) | 8080 | http://localhost:8080/actuator/health |
| catalog REST / gRPC | 8083 / 9090¹ | http://localhost:8083/api/v1/openapi/ui.html |
| user | 8081 | http://localhost:8081/swagger-ui/index.html |
| notification | 8082 | http://localhost:8082/swagger-ui/index.html |
| product | 8085 | http://localhost:8085/swagger-ui/index.html |
| order | 8084 | http://localhost:8084/swagger-ui/index.html |
| billing | 8086 | http://localhost:8086/swagger-ui/index.html |
| web (Vite) | 5174 | http://localhost:5174 |
| cms (Vite) | 5175 | http://localhost:5175 |

¹ catalog sirve todo (API, actuator, swagger) bajo el context-path `/api/v1`.
El gRPC usa el 9090 en nativo; containerizado se publica como 9091.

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
