import type { ReceiveStockRequest, StockLevel } from '../types/order.types';
import api from './axios';

// Administración de stock de order-ms vía gateway. Requiere ROLE_ADMIN (solo
// lo usa el CMS). El interceptor de `api` añade el Bearer.
export const stockApi = {
  // Consulta batch (1..100 ids): la tabla de productos pide su página entera de
  // una vez. Solo devuelve los productos con ficha de stock; los digitales y
  // los ids desconocidos se omiten (el front pinta "—").
  getLevels(productIds: string[]) {
    return api
      .get<StockLevel[]>('/stock', {
        params: { productIds: productIds.join(',') },
      })
      .then((r) => r.data);
  },

  // Entrada de mercancía (reposición). 404 si el producto no tiene ficha de
  // stock (borrador o digital).
  receiveStock(productId: string, data: ReceiveStockRequest) {
    return api
      .post<StockLevel>(`/stock/${productId}/receipts`, data)
      .then((r) => r.data);
  },
};
