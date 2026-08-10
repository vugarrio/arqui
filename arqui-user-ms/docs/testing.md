# Testing — arqui-user-ms

Estado **real** de la pirámide de tests, incluidos los huecos: un agente no debe asumir
cobertura que no existe.

## Qué hay hoy

| Tier | Dónde | Estado |
|---|---|---|
| Integración (contexto Spring + REST) | `arqui-user-ms-bootstrap/src/test/java` (`AuthLoginIntegrationTest`) | ✓ existe |
| Unitarios de dominio puro | `arqui-user-ms-domain/src/test` | ✗ no hay aún |
| Enforcement arquitectónico (ArchUnit) | — | ✗ no configurado (la policía es el compilador multi-módulo) |
| Testcontainers | — | ✗ no usado; los tests de integración usan la configuración de test del bootstrap |

Al añadir lógica de dominio nueva, el test unitario va en el módulo `domain` (sin Spring).

## Comandos

```bash
# Todo el micro (desde arqui-user-ms/)
mvn test

# Solo un módulo (p. ej. bootstrap, donde viven los de integración)
mvn -pl arqui-user-ms-bootstrap -am test

# Build completo sin tests (lo que hace start-all.sh)
mvn install -DskipTests
```

## Antes de dar una tarea por cerrada

Checklist de validación en [architecture.md](architecture.md#validación-antes-de-cerrar-una-tarea):
compilar, tests relacionados, y verificar que OpenAPI/wiring/separación de módulos siguen intactos.
