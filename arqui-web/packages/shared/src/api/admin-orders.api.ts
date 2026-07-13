import type {
  GetAdminOrdersParams,
  OrderPageResponse,
  OrderResponse,
} from '../types/order.types';
import api from './axios';

// Backoffice de pedidos de order-ms (fase 4) vía gateway. Requiere ROLE_ADMIN
// (solo lo usa el CMS): listado cross-usuario, detalle y las dos transiciones
// de gestor. El interceptor de `api` añade el Bearer.
export const adminOrdersApi = {
  getOrders(params?: GetAdminOrdersParams) {
    return api
      .get<OrderPageResponse>('/admin/orders', { params })
      .then((r) => r.data);
  },

  getOrder(id: string) {
    return api.get<OrderResponse>(`/admin/orders/${id}`).then((r) => r.data);
  },

  // PAID → SHIPPED. Sobre un estado distinto de PAID responde 409.
  ship(id: string) {
    return api
      .post<OrderResponse>(`/admin/orders/${id}/ship`)
      .then((r) => r.data);
  },

  // SHIPPED → DELIVERED. Sobre un estado distinto de SHIPPED responde 409.
  deliver(id: string) {
    return api
      .post<OrderResponse>(`/admin/orders/${id}/deliver`)
      .then((r) => r.data);
  },
};
