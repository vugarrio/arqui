import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider, createRouter } from '@tanstack/react-router'
import { routeTree } from './routeTree.gen'
import { setAuthHandlers } from '@/api/axios'
import { useAuthStore } from '@/stores/authStore'
import './styles/index.css'

// Conecta el interceptor de Axios con el store de auth sin crear dependencia circular
setAuthHandlers({
  tryRefresh: () => useAuthStore.getState().tryRefresh(),
})

// Si hay token en localStorage (recarga de página), restaurar la sesión
const { token, fetchMe, startExpirationWatch } = useAuthStore.getState()
if (token) {
  fetchMe()
  startExpirationWatch()
}

const router = createRouter({ routeTree })

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router
  }
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <RouterProvider router={router} />
  </StrictMode>
)
