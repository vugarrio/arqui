import type { CheckoutRequest, OrderResponse } from '@arqui/shared';
import { ordersApi } from '@arqui/shared';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { CART_KEY } from '@/features/cart/hooks/useCart';

// Un mismo Idempotency-Key durante todo el ciclo de vida del formulario de
// checkout: si el POST /orders falla por red y el usuario reintenta, el
// backend deduplica y devuelve el mismo pedido en vez de crear uno nuevo
// (contrato: 200 en reenvío idempotente, 201 en creación).
export function useCheckout() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({
      data,
      idempotencyKey,
    }: {
      data: CheckoutRequest;
      idempotencyKey: string;
    }) => ordersApi.checkout(data, idempotencyKey),
    onSuccess: (order: OrderResponse) => {
      // El pedido se crea vaciando el carrito en el backend; refrescamos la
      // cache local para que el header y la página de carrito lo reflejen.
      queryClient.invalidateQueries({ queryKey: CART_KEY });
      return order;
    },
  });
}
