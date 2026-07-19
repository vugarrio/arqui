import { notificationsApi, useAuthStore } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

// Lista de no leídas de la campanita. La queryKey ['notifications'] es la que
// invalida useNotificationStream con cada evento SSE: llega push → refetch.
export function useUnreadNotifications() {
  const userId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: ['notifications', userId],
    queryFn: () => notificationsApi.listWebUnread(userId!),
    enabled: !!userId,
  });
}

export function useMarkAsRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: notificationsApi.markAsRead,
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  });
}
