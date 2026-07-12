import type { CouponResponse, CreateCouponRequest } from '../types/order.types';
import api from './axios';

// Administración de cupones de order-ms (fase 4) vía gateway. Requiere
// ROLE_ADMIN (solo la usa el CMS). Los cupones no se editan: crear +
// desactivar (kill switch); te equivocaste → desactiva y crea otro.
export const couponsApi = {
  getCoupons() {
    return api.get<CouponResponse[]>('/coupons').then((r) => r.data);
  },

  createCoupon(data: CreateCouponRequest) {
    return api.post<CouponResponse>('/coupons', data).then((r) => r.data);
  },

  deactivateCoupon(code: string) {
    return api
      .post<CouponResponse>(`/coupons/${code}/deactivate`)
      .then((r) => r.data);
  },
};
