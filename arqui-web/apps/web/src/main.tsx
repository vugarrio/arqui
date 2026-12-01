import { setAuthHandlers, useAuthStore } from '@arqui/shared';
import { createRouter, RouterProvider } from '@tanstack/react-router';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { routeTree } from './routeTree.gen';
import './styles/index.css';

const router = createRouter({ routeTree });

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router;
  }
}

// Conecta el interceptor de Axios con el store de auth sin crear dependencia circular
setAuthHandlers({
  tryRefresh: () => useAuthStore.getState().tryRefresh(),
  // La web pública no tiene ruta /login (el login es modal): al expirar la
  // sesión se vuelve a la home, igual que hace el guard de _authenticated.
  onSessionExpired: () => {
    router.navigate({ to: '/' });
  },
});

// Si hay token en localStorage (recarga de página), restaurar la sesión
const { token, fetchMe, startExpirationWatch } = useAuthStore.getState();
if (token) {
  fetchMe();
  startExpirationWatch();
}

const rootElement = document.getElementById('root');
if (!rootElement) throw new Error('No se encontró el elemento #root');

createRoot(rootElement).render(
  <StrictMode>
    <RouterProvider router={router} />
  </StrictMode>
);
