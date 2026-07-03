# Convenciones comunes — Monorepo `arqui`

Reglas que aplican a **todos** los proyectos. Un hecho, una fuente: los micros enlazan aquí,
no copian. Si un micro se desvía, su `docs/decisions.md` debe decir por qué.

## Heterogeneidad de stack (deliberada)

| Micro | Java | Spring Boot | Por qué |
|---|---|---|---|
| arqui-user-ms | 21 | 3.5.x | línea conservadora/LTS: referencia de lo que corre hoy en producción corporativa |
| arqui-catalog-ms | 25 | 4.0.x | línea adelantada: valida la convivencia de Boot 4 en el mismo producto |
| arqui-notification-ms | 25 | 4.0.x | ídem catalog |

Esto es un monorepo de referencia: la convivencia de versiones es **intencional** (probar
migraciones y coexistencia), no deuda. `start-all.sh` gestiona los dos JAVA_HOME.

## Arquitectura hexagonal multi-módulo (los 3 micros)

```
arqui-<micro>/
├── *-domain/          ← Java PURO, cero framework
├── *-application/     ← casos de uso; depende solo de domain
├── *-infrastructure/  ← adapters (JPA, REST, gRPC, canales)
└── *-boot(strap)/     ← único JAR ejecutable
```

- El compilador es la policía: las dependencias entre módulos van en una sola dirección.
- **Naming Ports & Adapters estricto**: `XxxRepository` (port out), `XxxUseCase` (port in),
  `JpaXxxRepository` (adapter out). Prohibido: `Dao`, `IXxxService`, `XxxServiceImpl`.

## Raíces de paquete (estado real, aún sin unificar)

| Micro | Raíz |
|---|---|
| user-ms | `com.empresa.user` |
| catalog-ms | `io.github.icesoft` |
| notification-ms | `com.empresa.notification` |

Tres raíces distintas por origen histórico. Al crear código nuevo, **respeta la raíz del micro
donde trabajas**; la unificación sería una migración aparte, no un efecto lateral de otra tarea.

## API-first

1. Primero el contrato: `openapi.yaml` (REST) o `.proto` (gRPC).
2. El plugin de build genera interfaces y DTOs.
3. El controller implementa la interfaz generada — nunca se edita lo generado.

## Otras convenciones transversales

- **Virtual Threads activados en los 3 micros** (`spring.threads.virtual.enabled: true`):
  servicios I/O-bound con modelo imperativo, sin WebFlux.
- **Liquibase** en los 3 micros para migraciones → política y comandos en [liquibase.md](liquibase.md).
- **Database-per-service**: ver [architecture.md](architecture.md#persistencia).
- **Lombok**: catalog-ms lo usa (`lombok.config`); user-ms y notification-ms prefieren
  records/código explícito. No lo introduzcas donde no está.
- Frontend oficial: `arqui-web/` (npm workspaces, React 19); su stack y estructura interna
  viven en su propio [AGENTS.md](../arqui-web/AGENTS.md), no aquí.
