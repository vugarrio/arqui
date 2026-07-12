import type { CartResponse } from '@arqui/shared';
import { cartApi, selectIsAuthenticated, useAuthStore } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

export const CART_KEY = ['cart'];

// El carrito solo existe para sesión autenticada (deriva el cartId del JWT
// en el backend). Deshabilitada la query si no hay sesión para no disparar
// 401 innecesarios (p. ej. en el catálogo público).
export function useCartQuery() {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);

  return useQuery({
    queryKey: CART_KEY,
    queryFn: () => cartApi.getCart(),
    enabled: isAuthenticated,
    staleTime: 0,
  });
}

function useCartMutation<TArgs extends unknown[]>(
  fn: (...args: TArgs) => Promise<CartResponse>
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (args: TArgs) => fn(...args),
    onSuccess: (data) => {
      queryClient.setQueryData(CART_KEY, data);
    },
  });
}

export function useAddCartItem() {
  return useCartMutation<[{ productId: string; quantity: number }]>((item) =>
    cartApi.addItem(item)
  );
}

export function useChangeCartQuantity() {
  return useCartMutation<[string, number]>((productId, quantity) =>
    cartApi.changeQuantity(productId, { quantity })
  );
}

export function useRemoveCartItem() {
  return useCartMutation<[string]>((productId) =>
    cartApi.removeItem(productId)
  );
}

// Cupones (fase 4): aplicar valida en el backend (409 COUPON_REJECTED con
// reason si no vale) y devuelve el carrito con el bloque coupon; quitar es
// idempotente. El descuento del carrito es ESTIMACIÓN: el canje real es del checkout.
export function useApplyCoupon() {
  return useCartMutation<[string]>((code) => cartApi.applyCoupon({ code }));
}

export function useRemoveCoupon() {
  return useCartMutation<[]>(() => cartApi.removeCoupon());
}

export function useClearCart() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => cartApi.clearCart(),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: CART_KEY });
    },
  });
}

// Nº de líneas (no unidades) para el badge del header — cálculo derivado,
// no estado propio (evita duplicar la fuente de verdad del servidor).
export function useCartLineCount() {
  const { data } = useCartQuery();
  return data?.lines.length ?? 0;
}
