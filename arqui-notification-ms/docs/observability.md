# Observabilidad — arqui-notification-ms

## Estado actual

- Sin dashboards ni alertas: Prometheus/Grafana/Zipkin están comentados en
  `docker/docker-compose.yml` (aplica a todo el producto).
- Verificación en local: UI de mailpit para emails enviados y `curl -N` contra
  `/notifications/stream` para el canal SSE.

## El punto crítico a vigilar: SSE

Las conexiones SSE son estado vivo en memoria del pod. Cuando haya observabilidad real,
las métricas que importan (definidas en el diseño multi-pod,
[sse-multipod-fanout.md](sse-multipod-fanout.md)):

- conexiones SSE activas por pod
- notificaciones entregadas vs fallidas por canal (email/sms/web)
- lag de entrega (creación → emisión SSE)
- en multi-pod futuro: salud del pub/sub de distribución y del replay

## Límites conocidos

- **Single-pod**: sin distribución entre pods ni replay al reconectar; un redeploy corta las
  conexiones SSE y lo no entregado en vivo no se re-emite (queda solo persistido en BD).
- Los eventos de dominio no salen del proceso (sin broker): no hay pista de auditoría externa.
