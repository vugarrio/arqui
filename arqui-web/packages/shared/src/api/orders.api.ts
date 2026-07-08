import type {
  CheckoutRequest,
  GetOrdersParams,
  OrderPageResponse,
  OrderResponse,
  PaymentStartedResponse,
} from '../types/order.types';
import api from './axios';

// Cliente de order-ms (checkout, pedidos, pago) vía gateway. Requiere sesión
// (ROLE_USER); el interceptor de `api` añade el Bearer.
export const ordersApi = {
  // Idempotency-Key: UUID generado por el cliente (crypto.randomUUID) para
  // que un reintento de red o doble-clic no duplique el pedido (I-14).
  checkout(data: CheckoutRequest, idempotencyKey: string) {
    return api
      .post<OrderResponse>('/orders', data, {
        headers: { 'Idempotency-Key': idempotencyKey },
      })
      .then((r) => r.data);
  },

  getOrders(params?: GetOrdersParams) {
    return api
      .get<OrderPageResponse>('/orders', { params })
      .then((r) => r.data);
  },

  getOrder(id: string) {
    return api.get<OrderResponse>(`/orders/${id}`).then((r) => r.data);
  },

  // Cada llamada es un intento de pago nuevo (máx. 3, ver paymentAttemptsMax
  // en OrderResponse). El desenlace llega async por el callback del banco
  // mock: el front debe hacer polling de getOrder hasta que el estado salga
  // de PENDING_PAYMENT.
  startPayment(orderId: string) {
    return api
      .post<PaymentStartedResponse>(`/orders/${orderId}/payments`)
      .then((r) => r.data);
  },
};
