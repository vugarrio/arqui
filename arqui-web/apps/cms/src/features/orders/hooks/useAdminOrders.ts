import type { GetAdminOrdersParams } from '@arqui/shared';
import { adminOrdersApi } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

const ORDERS_KEY = 'admin-orders';
const ORDER_KEY = 'admin-order';

export function useAdminOrdersQuery(params?: GetAdminOrdersParams) {
  return useQuery({
    queryKey: [ORDERS_KEY, params],
    queryFn: () => adminOrdersApi.getOrders(params),
    placeholderData: (prev) => prev,
  });
}

export function useAdminOrderQuery(id: string | undefined) {
  return useQuery({
    queryKey: [ORDER_KEY, id],
    queryFn: () => adminOrdersApi.getOrder(id as string),
    enabled: !!id,
  });
}

export function useShipOrder() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => adminOrdersApi.ship(id),
    onSuccess: (_, id) => {
      queryClient.invalidateQueries({ queryKey: [ORDERS_KEY] });
      queryClient.invalidateQueries({ queryKey: [ORDER_KEY, id] });
    },
  });
}

export function useDeliverOrder() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => adminOrdersApi.deliver(id),
    onSuccess: (_, id) => {
      queryClient.invalidateQueries({ queryKey: [ORDERS_KEY] });
      queryClient.invalidateQueries({ queryKey: [ORDER_KEY, id] });
    },
  });
}
