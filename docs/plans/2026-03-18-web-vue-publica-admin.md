# Web Vue — Landing Pública + Área Admin — Implementation Plan

> **Para agentes:** Usar `@front-vue` para implementación. Usar `@dev-java` si se necesitan endpoints nuevos en el backend.

**Goal:** Crear una web Vue 3 con landing pública (logo + bienvenida + login/registro), saludo personalizado tras login, y dashboard de administración protegido por rol.

**Architecture:** SPA Vue 3 + Vite con dos zonas protegidas por Navigation Guards. Autenticación JWT delegada a `arqui-user-ms`. Estado global con Pinia. UI con PrimeVue (template Sakai para el admin).

**Tech Stack:** Vue 3 · Vite · Vue Router 4 · Pinia · Axios · PrimeVue 4

el modulo web publico y el modulo cms tiene que ser independientes con estilos propioos.

---

## Chunk 1: Scaffolding del proyecto

### Task 1: Crear el proyecto Vue 3

**Archivos:**
- Crear: `arqui-web/` (directorio raíz del proyecto frontend)
- Crear: `arqui-web/src/main.ts`
- Crear: `arqui-web/src/App.vue`
- Crear: `arqui-web/.env.local`
- Crear: `arqui-web/.env.example`

- [ ] **Step 1: Crear proyecto con Vite**

```bash
cd /ruta/del/workspace
npm create vite@latest arqui-web -- --template vue-ts
cd arqui-web
npm install
```

- [ ] **Step 2: Instalar dependencias**

```bash
npm install vue-router@4 pinia axios
npm install primevue@4 primeicons
npm install @primevue/themes
```

- [ ] **Step 3: Crear `.env.local`**

```bash
# arqui-web/.env.local
VITE_API_BASE_URL=http://localhost:8080
```

- [ ] **Step 4: Crear `.env.example`** (para el repositorio, sin valores reales)

```bash
# arqui-web/.env.example
VITE_API_BASE_URL=http://localhost:8080
```

- [ ] **Step 5: Verificar que arranca**

```bash
npm run dev
```
Esperado: Vite arranca en `http://localhost:5173`

- [ ] **Step 6: Commit**

```bash
git add arqui-web/
git commit -m "feat: scaffold Vue 3 + Vite + PrimeVue project"
```

---

### Task 2: Configurar PrimeVue en `main.ts`

**Archivos:**
- Modificar: `arqui-web/src/main.ts`

- [ ] **Step 1: Reemplazar `main.ts` con configuración completa**

```typescript
// arqui-web/src/main.ts
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import PrimeVue from 'primevue/config'
import Aura from '@primevue/themes/aura'
import 'primeicons/primeicons.css'

import App from './App.vue'
import router from './router'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(PrimeVue, {
  theme: {
    preset: Aura,
    options: { darkModeSelector: '.dark-mode' }
  }
})

app.mount('#app')
```

- [ ] **Step 2: Verificar que compila sin errores**

```bash
npm run build
```
Esperado: Build exitoso sin errores TypeScript.

- [ ] **Step 3: Commit**

```bash
git commit -am "feat: configure PrimeVue 4 with Aura theme"
```

---

## Chunk 2: Autenticación — Store y Service

### Task 3: Servicio HTTP base con Axios

**Archivos:**
- Crear: `arqui-web/src/services/api.ts`
- Crear: `arqui-web/src/services/auth.service.ts`
- Crear: `arqui-web/src/types/auth.types.ts`

- [ ] **Step 1: Crear tipos de autenticación**

```typescript
// arqui-web/src/types/auth.types.ts
export interface User {
  id: string
  name: string
  email: string
  role: 'USER' | 'ADMIN'
}

export interface LoginRequest {
  email: string
  password: string
}

export interface RegisterRequest {
  name: string
  email: string
  password: string
}

export interface AuthResponse {
  token: string
  user: User
}
```

- [ ] **Step 2: Crear instancia Axios con interceptors**

```typescript
// arqui-web/src/services/api.ts
import axios from 'axios'

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  headers: { 'Content-Type': 'application/json' }
})

// Inyecta el token JWT en cada petición
api.interceptors.request.use(config => {
  const token = localStorage.getItem('token')
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

// Redirige al login si el token expira
api.interceptors.response.use(
  response => response,
  error => {
    if (error.response?.status === 401) {
      localStorage.removeItem('token')
      window.location.href = '/'
    }
    return Promise.reject(error)
  }
)

export default api
```

- [ ] **Step 3: Crear auth service**

```typescript
// arqui-web/src/services/auth.service.ts
import api from './api'
import type { AuthResponse, LoginRequest, RegisterRequest } from '@/types/auth.types'

export const authService = {
  async login(data: LoginRequest): Promise<AuthResponse> {
    const response = await api.post<AuthResponse>('/api/auth/login', data)
    return response.data
  },

  async register(data: RegisterRequest): Promise<AuthResponse> {
    const response = await api.post<AuthResponse>('/api/auth/register', data)
    return response.data
  }
}
```

> **Nota:** Si `arqui-user-ms` aún no tiene estos endpoints, usar mocks temporales:
> ```typescript
> // Mock temporal — sustituir cuando el backend esté listo
> async login(data: LoginRequest): Promise<AuthResponse> {
>   return { token: 'mock-token', user: { id: '1', name: 'Carlos', email: data.email, role: 'USER' } }
> }
> ```

- [ ] **Step 4: Commit**

```bash
git add arqui-web/src/services/ arqui-web/src/types/
git commit -m "feat: add axios instance and auth service"
```

---

### Task 4: Store de autenticación con Pinia

**Archivos:**
- Crear: `arqui-web/src/stores/auth.ts`

- [ ] **Step 1: Crear el store**

```typescript
// arqui-web/src/stores/auth.ts
import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import { authService } from '@/services/auth.service'
import type { User, LoginRequest, RegisterRequest } from '@/types/auth.types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(null)
  const token = ref<string | null>(localStorage.getItem('token'))
  const loading = ref(false)
  const error = ref<string | null>(null)

  const isAuthenticated = computed(() => !!token.value)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')
  const userName = computed(() => user.value?.name ?? '')

  async function login(data: LoginRequest) {
    loading.value = true
    error.value = null
    try {
      const response = await authService.login(data)
      token.value = response.token
      user.value = response.user
      localStorage.setItem('token', response.token)
    } catch (e: any) {
      error.value = e.response?.data?.message ?? 'Error al iniciar sesión'
      throw e
    } finally {
      loading.value = false
    }
  }

  async function register(data: RegisterRequest) {
    loading.value = true
    error.value = null
    try {
      const response = await authService.register(data)
      token.value = response.token
      user.value = response.user
      localStorage.setItem('token', response.token)
    } catch (e: any) {
      error.value = e.response?.data?.message ?? 'Error al registrarse'
      throw e
    } finally {
      loading.value = false
    }
  }

  function logout() {
    user.value = null
    token.value = null
    localStorage.removeItem('token')
  }

  return { user, token, loading, error, isAuthenticated, isAdmin, userName, login, register, logout }
})
```

- [ ] **Step 2: Commit**

```bash
git add arqui-web/src/stores/
git commit -m "feat: add Pinia auth store with login/register/logout"
```

---

## Chunk 3: Routing

### Task 5: Configurar Vue Router con Navigation Guards

**Archivos:**
- Crear: `arqui-web/src/router/index.ts`

- [ ] **Step 1: Crear router**

```typescript
// arqui-web/src/router/index.ts
import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/views/public/HomeView.vue')
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('@/views/admin/DashboardView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true }
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/'
    }
  ]
})

// Guard global
router.beforeEach((to) => {
  const auth = useAuthStore()

  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { name: 'home' }
  }

  if (to.meta.requiresAdmin && !auth.isAdmin) {
    return { name: 'home' }
  }
})

export default router
```

- [ ] **Step 2: Commit**

```bash
git add arqui-web/src/router/
git commit -m "feat: configure Vue Router with auth guards"
```

---

## Chunk 4: Vistas

### Task 6: HomeView — Landing con login/registro y saludo personalizado

**Archivos:**
- Crear: `arqui-web/src/views/public/HomeView.vue`
- Crear: `arqui-web/src/components/auth/LoginForm.vue`
- Crear: `arqui-web/src/components/auth/RegisterForm.vue`
- Crear: `arqui-web/src/assets/logo.svg` (placeholder — sustituir por logo real)

- [ ] **Step 1: Crear `HomeView.vue`**

```vue
<!-- arqui-web/src/views/public/HomeView.vue -->
<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import LoginForm from '@/components/auth/LoginForm.vue'
import RegisterForm from '@/components/auth/RegisterForm.vue'

const auth = useAuthStore()
const router = useRouter()
const activeTab = ref<'login' | 'register'>('login')

function goToAdmin() {
  router.push('/admin')
}
</script>

<template>
  <div class="home-page">
    <!-- CABECERA -->
    <header class="home-header">
      <img src="@/assets/logo.svg" alt="Logo" class="logo" />
    </header>

    <!-- ZONA AUTENTICADO -->
    <main v-if="auth.isAuthenticated" class="welcome-section">
      <h1>¡Hola, {{ auth.userName }}! 👋</h1>
      <p>Bienvenido de nuevo.</p>
      <div class="actions">
        <Button v-if="auth.isAdmin" label="Ir al Panel Admin" icon="pi pi-th-large" @click="goToAdmin" />
        <Button label="Cerrar sesión" severity="secondary" icon="pi pi-sign-out" @click="auth.logout()" />
      </div>
    </main>

    <!-- ZONA NO AUTENTICADO -->
    <main v-else class="auth-section">
      <div class="welcome-text">
        <h1>Bienvenido</h1>
        <p>Accede a tu cuenta o créate una nueva.</p>
      </div>

      <div class="auth-card">
        <div class="tab-buttons">
          <button :class="{ active: activeTab === 'login' }" @click="activeTab = 'login'">
            Iniciar sesión
          </button>
          <button :class="{ active: activeTab === 'register' }" @click="activeTab = 'register'">
            Registrarse
          </button>
        </div>

        <LoginForm v-if="activeTab === 'login'" />
        <RegisterForm v-else />
      </div>
    </main>
  </div>
</template>

<style scoped>
.home-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 2rem;
  background: #f8f9fa;
}
.home-header { width: 100%; max-width: 480px; margin-bottom: 2rem; }
.logo { height: 48px; }
.auth-section, .welcome-section {
  width: 100%;
  max-width: 480px;
  display: flex;
  flex-direction: column;
  gap: 1.5rem;
}
.auth-card {
  background: white;
  border-radius: 12px;
  padding: 2rem;
  box-shadow: 0 2px 12px rgba(0,0,0,.08);
}
.tab-buttons {
  display: flex;
  gap: 0.5rem;
  margin-bottom: 1.5rem;
}
.tab-buttons button {
  flex: 1;
  padding: 0.6rem;
  border: 1px solid #dee2e6;
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
}
.tab-buttons button.active {
  background: var(--p-primary-color);
  color: white;
  border-color: var(--p-primary-color);
}
.actions { display: flex; gap: 1rem; flex-wrap: wrap; }
</style>
```

- [ ] **Step 2: Crear `LoginForm.vue`**

```vue
<!-- arqui-web/src/components/auth/LoginForm.vue -->
<script setup lang="ts">
import { ref } from 'vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const email = ref('')
const password = ref('')

async function handleLogin() {
  await auth.login({ email: email.value, password: password.value })
}
</script>

<template>
  <form @submit.prevent="handleLogin" class="auth-form">
    <Message v-if="auth.error" severity="error" :closable="false">{{ auth.error }}</Message>

    <div class="field">
      <label for="email">Email</label>
      <InputText id="email" v-model="email" type="email" required fluid />
    </div>

    <div class="field">
      <label for="password">Contraseña</label>
      <Password id="password" v-model="password" :feedback="false" required fluid />
    </div>

    <Button type="submit" label="Entrar" icon="pi pi-sign-in" :loading="auth.loading" fluid />
  </form>
</template>

<style scoped>
.auth-form { display: flex; flex-direction: column; gap: 1rem; }
.field { display: flex; flex-direction: column; gap: 0.4rem; }
label { font-size: 0.875rem; font-weight: 500; }
</style>
```

- [ ] **Step 3: Crear `RegisterForm.vue`**

```vue
<!-- arqui-web/src/components/auth/RegisterForm.vue -->
<script setup lang="ts">
import { ref } from 'vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const name = ref('')
const email = ref('')
const password = ref('')

async function handleRegister() {
  await auth.register({ name: name.value, email: email.value, password: password.value })
}
</script>

<template>
  <form @submit.prevent="handleRegister" class="auth-form">
    <Message v-if="auth.error" severity="error" :closable="false">{{ auth.error }}</Message>

    <div class="field">
      <label for="name">Nombre</label>
      <InputText id="name" v-model="name" required fluid />
    </div>

    <div class="field">
      <label for="reg-email">Email</label>
      <InputText id="reg-email" v-model="email" type="email" required fluid />
    </div>

    <div class="field">
      <label for="reg-password">Contraseña</label>
      <Password id="reg-password" v-model="password" required fluid />
    </div>

    <Button type="submit" label="Crear cuenta" icon="pi pi-user-plus" :loading="auth.loading" fluid />
  </form>
</template>

<style scoped>
.auth-form { display: flex; flex-direction: column; gap: 1rem; }
.field { display: flex; flex-direction: column; gap: 0.4rem; }
label { font-size: 0.875rem; font-weight: 500; }
</style>
```

- [ ] **Step 4: Crear logo placeholder**

```bash
# Copiar aquí el logo real del proyecto como arqui-web/src/assets/logo.svg
# Si no hay logo aún, crear un placeholder:
echo '<svg xmlns="http://www.w3.org/2000/svg" width="120" height="40"><text y="30" font-size="24" font-weight="bold" fill="#6366f1">MyApp</text></svg>' > arqui-web/src/assets/logo.svg
```

- [ ] **Step 5: Verificar en el navegador**

```bash
npm run dev
```
Abrir `http://localhost:5173`. Verificar:
- [ ] Se ve el logo y el mensaje de bienvenida
- [ ] Se ven las tabs Login / Registrarse
- [ ] El formulario de login muestra error si las credenciales son incorrectas
- [ ] Tras login correcto: aparece "¡Hola, [nombre]! 👋"
- [ ] El botón "Ir al Panel Admin" solo aparece si el usuario tiene rol ADMIN

- [ ] **Step 6: Commit**

```bash
git add arqui-web/src/
git commit -m "feat: add landing page with login/register and personalized greeting"
```

---

### Task 7: DashboardView — Área de administración

**Archivos:**
- Crear: `arqui-web/src/views/admin/DashboardView.vue`
- Crear: `arqui-web/src/components/layout/AdminLayout.vue`

- [ ] **Step 1: Crear layout del admin**

```vue
<!-- arqui-web/src/components/layout/AdminLayout.vue -->
<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

function logout() {
  auth.logout()
  router.push('/')
}
</script>

<template>
  <div class="admin-layout">
    <aside class="sidebar">
      <div class="sidebar-header">
        <img src="@/assets/logo.svg" alt="Logo" class="logo" />
      </div>
      <nav class="sidebar-nav">
        <RouterLink to="/admin" class="nav-item">
          <i class="pi pi-th-large" /> Dashboard
        </RouterLink>
        <!-- Añadir más secciones aquí según crezca el admin -->
      </nav>
      <div class="sidebar-footer">
        <span class="user-name">{{ auth.userName }}</span>
        <Button icon="pi pi-sign-out" text severity="secondary" @click="logout" />
      </div>
    </aside>

    <main class="admin-content">
      <slot />
    </main>
  </div>
</template>

<style scoped>
.admin-layout { display: flex; min-height: 100vh; }
.sidebar {
  width: 240px;
  background: #1e1e2e;
  color: white;
  display: flex;
  flex-direction: column;
  padding: 1.5rem 1rem;
}
.sidebar-header { margin-bottom: 2rem; }
.logo { height: 36px; filter: brightness(10); }
.sidebar-nav { flex: 1; display: flex; flex-direction: column; gap: 0.5rem; }
.nav-item {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.75rem 1rem;
  border-radius: 8px;
  color: #cdd6f4;
  text-decoration: none;
  transition: background 0.2s;
}
.nav-item:hover, .nav-item.router-link-active {
  background: rgba(255,255,255,.1);
  color: white;
}
.sidebar-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 1rem;
  border-top: 1px solid rgba(255,255,255,.1);
}
.user-name { font-size: 0.875rem; color: #cdd6f4; }
.admin-content { flex: 1; padding: 2rem; background: #f8f9fa; overflow-y: auto; }
</style>
```

- [ ] **Step 2: Crear `DashboardView.vue`**

```vue
<!-- arqui-web/src/views/admin/DashboardView.vue -->
<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import AdminLayout from '@/components/layout/AdminLayout.vue'

const auth = useAuthStore()
</script>

<template>
  <AdminLayout>
    <div class="dashboard">
      <h1 class="page-title">Dashboard</h1>
      <p class="page-subtitle">Bienvenido al panel de administración, {{ auth.userName }}.</p>

      <!-- Stats cards — conectar a APIs reales según necesidad -->
      <div class="stats-grid">
        <div class="stat-card">
          <div class="stat-icon"><i class="pi pi-users" /></div>
          <div class="stat-info">
            <span class="stat-label">Usuarios</span>
            <span class="stat-value">—</span>
          </div>
        </div>
        <!-- Añadir más cards según las APIs disponibles -->
      </div>

      <!-- Aquí irán las tablas, gráficas, etc. según crezca el admin -->
    </div>
  </AdminLayout>
</template>

<style scoped>
.dashboard { max-width: 1200px; }
.page-title { font-size: 1.75rem; font-weight: 700; margin-bottom: 0.25rem; }
.page-subtitle { color: #6c757d; margin-bottom: 2rem; }
.stats-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 1.5rem; }
.stat-card {
  background: white;
  border-radius: 12px;
  padding: 1.5rem;
  display: flex;
  align-items: center;
  gap: 1rem;
  box-shadow: 0 1px 4px rgba(0,0,0,.06);
}
.stat-icon { font-size: 2rem; color: var(--p-primary-color); }
.stat-info { display: flex; flex-direction: column; }
.stat-label { font-size: 0.8rem; color: #6c757d; text-transform: uppercase; letter-spacing: .05em; }
.stat-value { font-size: 1.75rem; font-weight: 700; }
</style>
```

- [ ] **Step 3: Verificar protección de ruta**

Abrir `http://localhost:5173/admin` sin estar logado.
Esperado: redirige a `/` automáticamente.

Logarse con usuario sin rol ADMIN.
Esperado: redirige a `/` (sin el botón de admin visible).

- [ ] **Step 4: Commit**

```bash
git add arqui-web/src/
git commit -m "feat: add admin dashboard with sidebar layout and route guard"
```

---

## Chunk 5: Conectar con arqui-user-ms

### Task 8: Verificar endpoints de autenticación en arqui-user-ms

- [ ] **Step 1: Confirmar que existen estos endpoints en arqui-user-ms**

| Método | Endpoint | Body | Respuesta |
|--------|----------|------|-----------|
| POST | `/api/auth/login` | `{ email, password }` | `{ token, user: { id, name, email, role } }` |
| POST | `/api/auth/register` | `{ name, email, password }` | `{ token, user: { id, name, email, role } }` |

Si no existen → solicitar a `@dev-java` que los implemente en `arqui-user-ms`.

- [ ] **Step 2: Verificar CORS en arqui-user-ms**

El backend Spring Boot necesita permitir peticiones desde `http://localhost:5173`:

```java
// En arqui-user-ms infrastructure — pedir a @dev-java si no está configurado
@Bean
public CorsConfigurationSource corsConfigurationSource() {
    var config = new CorsConfiguration();
    config.setAllowedOrigins(List.of("http://localhost:5173"));
    config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
    config.setAllowedHeaders(List.of("*"));
    config.setAllowCredentials(true);
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", config);
    return source;
}
```

- [ ] **Step 3: Probar flujo completo end-to-end**

```
1. Arrancar arqui-user-ms en puerto 8080
2. Arrancar arqui-web en puerto 5173
3. Ir a http://localhost:5173
4. Registrar usuario nuevo
5. Verificar que aparece "¡Hola, [nombre]!"
6. Cerrar sesión
7. Volver a hacer login
8. Si el usuario es ADMIN: verificar acceso a /admin
9. Si el usuario es USER: verificar que /admin redirige a home
```

- [ ] **Step 4: Commit final**

```bash
git commit -am "feat: complete auth flow connected to arqui-user-ms"
```

---

## Resumen de lo que construye este plan

```
arqui-web/
├── src/
│   ├── types/auth.types.ts          ← Tipos TypeScript
│   ├── services/
│   │   ├── api.ts                   ← Axios + interceptors JWT
│   │   └── auth.service.ts          ← login(), register()
│   ├── stores/auth.ts               ← Pinia: usuario, token, isAdmin
│   ├── router/index.ts              ← Rutas + guards auth/admin
│   ├── components/
│   │   ├── auth/LoginForm.vue
│   │   ├── auth/RegisterForm.vue
│   │   └── layout/AdminLayout.vue
│   └── views/
│       ├── public/HomeView.vue      ← Landing + login/registro + saludo
│       └── admin/DashboardView.vue  ← Panel admin (protegido)
└── .env.local                       ← VITE_API_BASE_URL
```

**Agente responsable de la implementación:** `@front-vue`
**Dependencia de backend:** `arqui-user-ms` debe tener `/api/auth/login` y `/api/auth/register`
