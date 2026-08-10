# Testing — arqui-notification-ms

Estado **real**: este micro **no tiene tests todavía** en ningún módulo. Es el hueco de calidad
más grande del monorepo; no asumas cobertura al refactorizar.

## Qué debería haber (cuando se aborde)

| Tier | Dónde iría | Prioridad sugerida |
|---|---|---|
| Unitarios de dominio (máquina de estados de `Notification`) | `arqui-notification-ms-domain/src/test` | alta — es la lógica más rica |
| Casos de uso con puertos mockeados | `arqui-notification-ms-application/src/test` | alta |
| Integración REST + SSE | `arqui-notification-ms-bootstrap/src/test` | media |
| Canales (email contra mailpit) | `-channels/src/test` | media |

## Comandos

```bash
# Desde arqui-notification-ms/ (hoy solo compila; no hay tests que ejecutar)
mvn install

# Prueba manual del canal email en local: levantar compose (mailpit) y usar
# la colección Postman del workspace; el correo aparece en la UI de mailpit.
# Prueba manual SSE:
curl -N http://localhost:8082/notifications/stream
```

## Regla

- Cualquier tarea que toque la máquina de estados de `Notification` debería dejar tras de sí
  el primer test unitario de dominio, no ampliar el hueco.
