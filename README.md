# arqui-web — Frontend React 19

Frontend de administración del workspace `arqui`. Migrado desde `arqui-web-vue` (Vue 3 + PrimeVue) a React 19.

## Template base

| | |
|---|---|
| **Nombre** | shadcn-admin |
| **Autor** | satnaing |
| **Repositorio** | https://github.com/satnaing/shadcn-admin |
| **Demo** | https://shadcn-admin.netlify.app |
| **Licencia** | MIT |

El proyecto usa shadcn-admin como base visual: su sistema de tema CSS (`oklch`), los componentes `shadcn/ui`, el sidebar Radix UI y el layout del CMS. La lógica de negocio (auth, API, rutas, features) es propia y se mantiene desacoplada del template mediante layouts modulares en TanStack Router (`_public.tsx` para la web pública, `_authenticated.tsx` para el CMS).

## Arranque rápido

```bash
npm install
npm run dev      # http://localhost:5174
```

> El plugin de TanStack Router genera `src/routeTree.gen.ts` automáticamente al arrancar. No crear ese fichero a mano.

---

## URLs

### Web pública

| URL | Página | Sin sesión | Con sesión |
|---|---|---|---|
| `http://localhost:5174/` | Home | "Hola, desconocido" + caja de login | "Hola, {nombre}" + botón "Ir al panel de administración" (solo si `ROLE_ADMIN`) + botón "Cerrar sesión" |
| `http://localhost:5174/register` | Registro | Formulario de alta | Redirige a `/` |

`/` **no** redirige automáticamente al CMS: es la home pública real, siempre visible tanto autenticado como no. El acceso al CMS es un botón explícito que solo aparece si el usuario tiene `ROLE_ADMIN`.

### CMS de administración (requiere login + `ROLE_ADMIN`)

| URL | Página |
|---|---|
| `http://localhost:5174/cms` | Dashboard |
| `http://localhost:5174/cms/users` | Gestión de usuarios |

Si se accede a una URL de `/cms/*` sin sesión (o sin `ROLE_ADMIN`), el guard de `_authenticated.tsx` redirige a `/`.

---

## Stack

| Responsabilidad | Librería | Versión |
|---|---|---|
| UI framework | React | 19 |
| Build | Vite | 7 |
| Routing | TanStack Router (file-based) | 1.x |
| Server state | TanStack Query | 5 |
| Estado global (auth) | Zustand | 5 |
| Componentes UI | shadcn/ui | — |
| Estilos | Tailwind CSS | 4 (sin `tailwind.config.js`) |
| Primitivas UI | Radix UI | — |
| HTTP client | Axios | 1.x |
| Formularios | react-hook-form | 7 |
| Validación | Zod | 3 |
| Iconos | lucide-react | — |
| Toasts | sonner | — |
| Lenguaje | TypeScript | 5.9 |
| Linter / Formatter | Biome | 2 |
| Tests unitarios | Vitest + Testing Library | — |

### Por qué este stack

- **TanStack Router** en lugar de React Router: type-safe en tiempo de compilación, el compilador obliga a manejar todos los casos de las rutas.
- **TanStack Query** en lugar de Pinia+fetch: gestión declarativa del ciclo de vida de los datos remotos (loading, error, caché, invalidación).
- **Zustand** para el estado de autenticación: mínimo boilerplate, permite acceso síncrono fuera de React via `getState()` (necesario en los guards del router).
- **shadcn/ui + Tailwind v4**: componentes sin lock-in de librería, copiados al proyecto, estilados con variables CSS nativas.

---

## Scripts

```bash
npm run dev            # Vite dev server con HMR en :5174
npm run build          # tsc + vite build
npm run preview        # Sirve el build de producción
npm run test           # Vitest (modo watch)
npm run type-check     # tsc --noEmit sin emitir ficheros
npm run lint           # Biome check
npm run lint:fix       # Biome check --write
npm run format         # Biome format --write
```

---

## Estructura del proyecto

```
arqui-web/
├── index.html
├── vite.config.ts
├── tsconfig.json / tsconfig.app.json / tsconfig.node.json
├── biome.json
├── postcss.config.js
├── .env                          ← VITE_API_BASE_URL
└── src/
    ├── main.tsx                  ← Punto de entrada (RouterProvider)
    ├── index.css                 ← Tailwind v4 + variables CSS del tema
    ├── routeTree.gen.ts          ← Auto-generado por TanStack Router (no editar)
    │
    ├── api/                      ← Capa HTTP
    │   ├── axios.ts              ← Instancia Axios con interceptores JWT + refresh
    │   ├── auth.api.ts
    │   ├── users.api.ts
    │   └── roles.api.ts
    │
    ├── components/
    │   ├── ui/                   ← Componentes shadcn/ui (copiados, editables)
    │   └── layout/
    │       ├── AdminLayout.tsx   ← Sidebar + topbar mobile
    │       └── AppNav.tsx
    │
    ├── features/                 ← Código organizado por dominio de UI
    │   ├── auth/
    │   │   ├── components/       ← LoginForm, RegisterForm
    │   │   ├── hooks/            ← useAuth
    │   │   └── schemas/          ← auth.schema (Zod)
    │   └── users/
    │       ├── components/       ← UserTable, UserTableToolbar, UserFormDialog,
    │       │                        UserDeleteDialog, UserRoleBadge,
    │       │                        UserStatusBadge, UserAvatarCell
    │       ├── hooks/            ← useUsersQuery, useCreateUser, useUpdateUser,
    │       │                        useAssignRoles, useChangeUserStatus, useDeleteUser,
    │       │                        useRolesQuery
    │       └── schemas/          ← user.schema (Zod)
    │
    ├── lib/
    │   └── utils.ts              ← cn() — combina clsx + tailwind-merge
    │
    ├── routes/                   ← File-based routing (TanStack Router)
    │   ├── __root.tsx            ← QueryClientProvider + Toaster
    │   ├── index.tsx             ← / (login público o redirect a /cms)
    │   ├── _authenticated.tsx    ← Guard de autenticación + AdminLayout
    │   └── _authenticated/
    │       └── cms/
    │           ├── index.tsx     ← /cms — Dashboard
    │           └── users/
    │               └── index.tsx ← /cms/users — Gestión de usuarios
    │
    ├── stores/
    │   └── authStore.ts          ← Zustand: token, usuario, roles, timer JWT
    │
    └── types/
        ├── auth.types.ts
        └── user-management.types.ts
```

---

## Módulos

### `api/` — Capa HTTP

**`axios.ts`** — instancia única de Axios con dos interceptores:

- **Request**: inyecta `Authorization: Bearer <token>` desde `localStorage` en cada petición.
- **Response**: ante un `401`, lanza un refresh token (singleton promise — si hay varias peticiones fallando simultáneamente, solo se hace una llamada a `/auth/refresh`). Si el refresh falla, hace logout y guarda la URL actual en `sessionStorage` para redirigir tras el siguiente login.

```
GET  /auth/login     → auth.api.ts
POST /auth/register  → auth.api.ts
POST /auth/refresh   → auth.api.ts
GET  /users/me       → auth.api.ts

GET    /users           → users.api.ts   (paginado + filtros)
GET    /users/:id       → users.api.ts
POST   /users           → users.api.ts
PUT    /users/:id       → users.api.ts
PUT    /users/:id/roles → users.api.ts
PATCH  /users/:id/status → users.api.ts
DELETE /users/:id       → users.api.ts

GET  /roles             → roles.api.ts
```

Todas las llamadas apuntan a `VITE_API_BASE_URL` (`.env`), que en local es `http://localhost:8081/api` (`arqui-user-ms`).

---

### `stores/authStore.ts` — Estado de autenticación

Zustand store con la lógica de sesión completa:

| Estado | Tipo | Descripción |
|---|---|---|
| `token` | `string \| null` | JWT de acceso (persiste en localStorage) |
| `refreshToken` | `string \| null` | Token de refresco (persiste en localStorage) |
| `user` | `User \| null` | Datos del usuario autenticado |
| `loading` | `boolean` | Petición en curso (login / register) |
| `error` | `string \| null` | Último error de autenticación |
| `sessionWarning` | `boolean` | `true` cuando quedan < 300 s de sesión |
| `sessionSecondsLeft` | `number` | Segundos restantes del token actual |

**Selectores exportados** (para uso con `useAuthStore(selector)`):
- `selectIsAuthenticated` — `!!token`
- `selectIsAdmin` — `roles.includes('ROLE_ADMIN')`
- `selectUserName` — `firstName + lastName`

**`authGetters`** — getters síncronos via `getState()` para usar fuera de componentes React (guards del router, interceptores Axios).

**Timer de expiración**: `startExpirationWatch()` arranca un `setInterval` de 1 segundo que decodifica el JWT, actualiza `sessionSecondsLeft`, lanza `sessionWarning` cuando quedan < 5 minutos y ejecuta `tryRefresh()` cuando el token expira.

---

### `features/auth/` — Autenticación pública

| Fichero | Descripción |
|---|---|
| `components/LoginForm.tsx` | Formulario email + contraseña con react-hook-form + Zod. Muestra el error del store bajo el botón. |
| `components/RegisterForm.tsx` | Formulario de registro (nombre, apellidos, email, contraseña). |
| `schemas/auth.schema.ts` | Esquemas Zod para validar los formularios. |
| `hooks/useAuth.ts` | Hook de conveniencia que expone el store. |

---

### `features/users/` — Gestión de usuarios (CMS)

#### Componentes

| Componente | Descripción |
|---|---|
| `UserTable` | Tabla paginada con columnas: avatar+nombre, email, roles, estado, acciones. Paginación y ordenación manual (server-side). |
| `UserTableToolbar` | Barra superior: búsqueda con debounce, filtro por rol, filtro por estado, botón "Nuevo usuario". |
| `UserFormDialog` | Dialog con dos formularios internos: `CreateForm` (con campo contraseña) y `EditForm` (con campo estado). Validación Zod. Sección de dirección opcional. |
| `UserDeleteDialog` | AlertDialog de confirmación de borrado. |
| `UserRoleBadge` | Badge por cada rol asignado, sin el prefijo `ROLE_`. |
| `UserStatusBadge` | Badge de estado: ACTIVE (verde), INACTIVE (gris), SUSPENDED (rojo). |
| `UserAvatarCell` | Avatar con iniciales (firstName[0] + lastName[0]) + nombre completo. |

#### Hooks (TanStack Query)

```ts
useUsersQuery(params?)      // GET /users — lista paginada
useRolesQuery()             // GET /roles — caché 5 min
useCreateUser()             // POST /users
useUpdateUser()             // PUT /users/:id
useAssignRoles()            // PUT /users/:id/roles
useChangeUserStatus()       // PATCH /users/:id/status
useDeleteUser()             // DELETE /users/:id
```

Todas las mutaciones invalidan `queryKey: ['users']` en `onSuccess`, lo que fuerza un refetch automático de la tabla.

---

## Routing (TanStack Router)

El plugin Vite (`TanStackRouterVite`) escanea `src/routes/` y genera `routeTree.gen.ts` en cada arranque o cambio de fichero.

```
/                    → routes/index.tsx — Home pública, sin auto-redirect
                       · Si no auth → "Hola, desconocido" + login card (con enlace a /register)
                       · Si auth → "Hola, {nombre}" + botón "Ir al panel de administración"
                         (solo si ROLE_ADMIN) + botón "Cerrar sesión"

/register            → routes/register.tsx
                       · Página de registro (con enlace de vuelta a /)
                       · Si auth → redirect / (la home resuelve el resto)

/_authenticated      → routes/_authenticated.tsx
                       · beforeLoad: comprueba token (getState() síncrono)
                       · Si no auth → redirect /
                       · Layout: AdminLayout (sidebar + topbar mobile)

/_authenticated/cms          → routes/_authenticated/cms/index.tsx
                               Dashboard con bienvenida al usuario

/_authenticated/cms/users    → routes/_authenticated/cms/users/index.tsx
                               Gestión completa de usuarios (CRUD)
```

**Guard de autenticación** en `_authenticated.tsx`:

```ts
beforeLoad: () => {
  const { token } = useAuthStore.getState()   // síncrono, fuera de React
  if (!token) throw redirect({ to: '/' })
}
```

---

## Template del módulo de administración

Patrón para añadir una nueva sección al CMS. Ejemplo: módulo de **Roles**.

### 1. API (si no existe)

```ts
// src/api/roles.api.ts  ← ya existe; añadir métodos si faltan
export const rolesApi = {
  getRoles: () => api.get<Role[]>('/roles').then(r => r.data),
  createRole: (data: CreateRoleRequest) =>
    api.post<Role>('/roles', data).then(r => r.data),
  deleteRole: (id: string) => api.delete(`/roles/${id}`),
}
```

### 2. Tipos

```ts
// src/types/role-management.types.ts
export interface Role {
  id: string
  name: string
  description?: string
}

export interface CreateRoleRequest {
  name: string
  description?: string
}
```

### 3. Schema Zod

```ts
// src/features/roles/schemas/role.schema.ts
import { z } from 'zod'

export const createRoleSchema = z.object({
  name: z.string().min(2, 'Mínimo 2 caracteres'),
  description: z.string().optional(),
})

export type CreateRoleFormValues = z.infer<typeof createRoleSchema>
```

### 4. Hooks TanStack Query

```ts
// src/features/roles/hooks/useRoles.ts
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { rolesApi } from '@/api/roles.api'
import type { CreateRoleRequest } from '@/types/role-management.types'

const ROLES_KEY = 'roles'

export function useRolesQuery() {
  return useQuery({
    queryKey: [ROLES_KEY],
    queryFn: rolesApi.getRoles,
  })
}

export function useCreateRole() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (data: CreateRoleRequest) => rolesApi.createRole(data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [ROLES_KEY] })
    },
  })
}

export function useDeleteRole() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: string) => rolesApi.deleteRole(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [ROLES_KEY] })
    },
  })
}
```

### 5. Página (ruta TanStack Router)

```tsx
// src/routes/_authenticated/cms/roles/index.tsx
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { toast } from 'sonner'
import { useRolesQuery, useCreateRole, useDeleteRole } from '@/features/roles/hooks/useRoles'

function RolesPage() {
  const [formOpen, setFormOpen] = useState(false)
  const { data: roles = [], isLoading } = useRolesQuery()
  const createRole = useCreateRole()
  const deleteRole = useDeleteRole()

  async function onConfirmDelete(id: string) {
    try {
      await deleteRole.mutateAsync(id)
      toast.success('Rol eliminado')
    } catch {
      toast.error('No se pudo eliminar el rol')
    }
  }

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Gestión de roles</h1>
        <p className="text-[hsl(var(--muted-foreground))]">
          Administra los roles disponibles en el sistema.
        </p>
      </div>

      <div className="rounded-xl border border-[hsl(var(--border))] bg-[hsl(var(--background))] p-6 shadow-sm">
        {/* toolbar + tabla aquí */}
      </div>

      {/* dialogs aquí */}
    </div>
  )
}

export const Route = createFileRoute('/_authenticated/cms/roles/')({
  component: RolesPage,
})
```

### 6. Enlace en el sidebar

```tsx
// src/components/layout/AdminLayout.tsx — array navItems
const navItems: NavItem[] = [
  { label: 'Dashboard', to: '/cms', icon: <LayoutDashboard className="h-4 w-4" />, exact: true },
  { label: 'Usuarios',  to: '/cms/users', icon: <Users className="h-4 w-4" /> },
  { label: 'Roles',     to: '/cms/roles', icon: <ShieldCheck className="h-4 w-4" /> }, // ← nuevo
]
```

El plugin de Vite detecta el nuevo fichero de ruta y regenera `routeTree.gen.ts` automáticamente.

---

## Variables de entorno

| Variable | Valor local | Descripción |
|---|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8081` | Base URL de todos los microservicios |

En producción o staging crear `.env.production` con la URL real.

---

## Microservicios backend

| Servicio | Puerto | APIs consumidas |
|---|---|---|
| `arqui-user-ms` | 8081 | `/auth/*`, `/users/*`, `/roles` |
| `arqui-catalog-ms` | 8080 | (pendiente) |
| `arqui-notification-ms` | 8082 | (pendiente) |

Usuarios de prueba (seed en `userdb`):

| Email | Contraseña | Rol |
|---|---|---|
| `admin@empresa.com` | `Admin1234!` | `ROLE_ADMIN` |
| `user@empresa.com` | `User1234!` | `ROLE_USER` |
