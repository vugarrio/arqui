import { rolesFromToken, useAuthStore } from '@arqui/shared';
import { createFileRoute, redirect } from '@tanstack/react-router';
import { CmsLayout } from '@/components/layout/cms-layout';

// Guard del CMS: exige sesión Y rol de administrador.
// Los roles se leen del claim `roles` del JWT (síncrono, no espera a fetchMe).
// El backend valida igualmente en cada endpoint — esto es UX, no la frontera de seguridad.
export const Route = createFileRoute('/_authenticated')({
  beforeLoad: () => {
    const { token } = useAuthStore.getState();
    if (!token || !rolesFromToken(token).includes('ROLE_ADMIN')) {
      throw redirect({ to: '/login' });
    }
  },
  component: CmsLayout,
});
