# Testing — arqui-web

## Qué hay

- **Vitest + Testing Library** configurados por app (jsdom); los tests viven en `src/test/`
  y junto a los componentes de cada app.
- **Biome** como lint/format (falla el CI local antes que un test).
- **Type-check** (`tsc -b`) como primera red: el tipado de TanStack Router y Zod atrapa
  muchos errores sin escribir tests.

## Comandos (desde la raíz de arqui-web/)

```bash
npm run test          # tests de todos los workspaces
npm run type-check    # tsc -b en todos
npm run lint          # Biome
npm run build         # vite build + tsc -b (la verificación completa)

# Una sola app
npm run test --workspace apps/cms
```

## Reglas

- Los tests de componentes usan Testing Library: aserciones sobre lo que ve el usuario,
  no sobre el estado interno.
- La lógica compartida (`@arqui/shared`: schemas, stores, api) se testea en el paquete,
  no repetida en cada app.
- No mockear el guard para "hacer pasar" un test de ruta protegida: si el guard estorba,
  el test está probando la capa equivocada.
