# Agente de Copilot para `arqui-user-ms`

Este espacio añade contexto e instrucciones para usar Copilot en este repo sin tocar los artefactos de la otra IA.

## Archivos principales
- `copilot-instructions.md`: reglas globales del repo para Copilot.
- `context/project-overview.md`: contexto funcional y técnico del microservicio.
- `context/architecture-rules.md`: reglas por módulo y criterio de ubicación.
- `context/active-decisions.md`: decisiones activas aprobadas por el usuario.
- `prompts/arch-21-copilot.prompt.md`: prompt general del agente.
- `prompts/implementar-seguridad-jwt.prompt.md`: prompt específico para JWT y Spring Security.

## Orden recomendado de uso
1. Abrir `copilot-instructions.md`.
2. Confirmar `context/active-decisions.md`.
3. Usar el prompt general o el especializado según la tarea.
4. Validar cambios con build/tests del módulo afectado.

## Principios fijados
- Arquitectura hexagonal estricta.
- Controllers implementan OpenAPI.
- JWT con claim `roles`.
- Authorities con prefijo `ROLE_`.
- Virtual Threads habilitados.
- Seguridad técnica en `infrastructure`; `bootstrap` fino.

## Nota
Si cambian decisiones arquitectónicas, actualiza primero `context/active-decisions.md`.

