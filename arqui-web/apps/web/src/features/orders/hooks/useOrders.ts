import type { GetOrdersParams, OrderResponse } from '@arqui/shared';
import { ordersApi } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

const ORDERS_KEY = 'orders';
const ORDER_KEY = 'order';

export function useOrdersQuery(params?: GetOrdersParams) {
  return useQuery({
    queryKey: [ORDERS_KEY, params],
    queryFn: () => ordersApi.getOrders(params),
    placeholderData: (prev) => prev,
  });
}

const TERMINAL_STATUSES: OrderResponse['status'][] = [
  'PAID',
  'SHIPPED',
  'DELIVERED',
  'EXPIRED',
  'PAYMENT_FAILED',
  'CANCELLED',
];

// El pago es asíncrono: tras el 202 de POST /payments, el banco mock
// resuelve por callback en ~1s y el pedido pasa a PAID (o PAYMENT_FAILED).
// Hacemos polling de GET /orders/{id} mientras siga PENDING_PAYMENT; en
// cuanto sale de ese estado dejamos de refrescar (refetchInterval a false).
export function useOrderQuery(orderId: string | undefined) {
  return useQuery({
    queryKey: [ORDER_KEY, orderId],
    queryFn: () => ordersApi.getOrder(orderId as string),
    enabled: !!orderId,
    refetchInterval: (query) => {
      const status = query.state.data?.status;
      if (!status || TERMINAL_STATUSES.includes(status)) return false;
      return 1_500;
    },
  });
}

export function useStartPayment(orderId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => ordersApi.startPayment(orderId),
    onSuccess: () => {
      // Fuerza al polling a reanudar de inmediato tras iniciar el intento.
      queryClient.invalidateQueries({ queryKey: [ORDER_KEY, orderId] });
    },
  });
}
