import type {
  AddItemRequest,
  ApplyCouponRequest,
  CartResponse,
  ChangeQuantityRequest,
} from '../types/order.types';
import api from './axios';

// Cliente de order-ms (carrito) vía gateway. Requiere sesión (ROLE_USER);
// el interceptor de `api` añade el Bearer. El cartId se deriva del token
// en el backend, nunca lo enviamos desde el cliente.
export const cartApi = {
  getCart() {
    return api.get<CartResponse>('/cart').then((r) => r.data);
  },

  addItem(data: AddItemRequest) {
    return api.post<CartResponse>('/cart/items', data).then((r) => r.data);
  },

  changeQuantity(productId: string, data: ChangeQuantityRequest) {
    return api
      .put<CartResponse>(`/cart/items/${productId}`, data)
      .then((r) => r.data);
  },

  removeItem(productId: string) {
    return api
      .delete<CartResponse>(`/cart/items/${productId}`)
      .then((r) => r.data);
  },

  clearCart() {
    return api.delete<void>('/cart').then((r) => r.data);
  },

  // Cupones (fase 4): aplicar valida HOY y anota (409 COUPON_REJECTED con
  // reason si no vale); el canje real ocurre en el checkout. Quitar es idempotente.
  applyCoupon(data: ApplyCouponRequest) {
    return api.put<CartResponse>('/cart/coupon', data).then((r) => r.data);
  },

  removeCoupon() {
    return api.delete<CartResponse>('/cart/coupon').then((r) => r.data);
  },
};
