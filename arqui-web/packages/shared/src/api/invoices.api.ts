import type {
  GetInvoicesParams,
  InvoicePageResponse,
  InvoiceResponse,
} from '../types/invoice.types';
import api from './axios';

// Cliente de billing-ms (fase 4) vía gateway. Toda la superficie exige JWT; el
// interceptor de `api` añade el Bearer. La factura se emite async al consumir
// OrderPaid, así que getByOrder puede devolver 404 unos segundos tras el pago
// ("generándose") — el hook lo trata con polling suave.
export const invoicesApi = {
  getByOrder(orderId: string) {
    return api
      .get<InvoiceResponse>(`/invoices/by-order/${orderId}`)
      .then((r) => r.data);
  },

  getInvoice(invoiceId: string) {
    return api
      .get<InvoiceResponse>(`/invoices/${invoiceId}`)
      .then((r) => r.data);
  },

  // Listado paginado del CMS (solo gestor), orden por emisión descendente.
  list(params?: GetInvoicesParams) {
    return api
      .get<InvoicePageResponse>('/invoices', { params })
      .then((r) => r.data);
  },

  // El PDF se renderiza bajo demanda en el micro; aquí llega como blob y se
  // fuerza la descarga con el nombre del contrato (Content-Disposition).
  async downloadPdf(invoiceId: string, filename: string) {
    const response = await api.get(`/invoices/${invoiceId}/pdf`, {
      responseType: 'blob',
    });
    const url = URL.createObjectURL(response.data as Blob);
    try {
      const link = document.createElement('a');
      link.href = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      link.remove();
    } finally {
      URL.revokeObjectURL(url);
    }
  },
};
