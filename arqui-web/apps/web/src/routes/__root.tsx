import { handleServerError } from '@arqui/shared';
import {
  QueryCache,
  QueryClient,
  QueryClientProvider,
} from '@tanstack/react-query';
import { createRootRoute, Outlet } from '@tanstack/react-router';
import { Toaster } from '@/components/ui/sonner';
import { useNotificationStream } from '@/features/notifications/hooks/useNotificationStream';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 30_000,
    },
  },
  queryCache: new QueryCache({ onError: handleServerError }),
});

// El hook del stream necesita el QueryClientProvider, así que vive en un hijo
// del provider. Se autolimita a sesiones autenticadas (no abre stream sin JWT).
function NotificationStreamMount() {
  useNotificationStream();
  return null;
}

function RootComponent() {
  return (
    <QueryClientProvider client={queryClient}>
      <Outlet />
      <NotificationStreamMount />
      <Toaster />
    </QueryClientProvider>
  );
}

export const Route = createRootRoute({
  component: RootComponent,
});
