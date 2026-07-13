import type { InvoiceResponse } from '@arqui/shared';
import { invoicesApi } from '@arqui/shared';
import { useMutation, useQuery } from '@tanstack/react-query';
import { AxiosError } from 'axios';

const INVOICE_BY_ORDER_KEY = 'invoice-by-order';

// Nº máximo de sondeos del 404 antes de rendirse (~40s a 2.5s): si el pedido
// está pagado la factura llega en segundos; pasado ese margen es un problema
// real y dejamos de sondear (el usuario puede refrescar con el botón).
const MAX_POLLS = 16;
const POLL_MS = 2_500;

function is404(error: unknown): boolean {
  return error instanceof AxiosError && error.response?.status === 404;
}

// La factura se emite de forma asíncrona al consumir OrderPaid: durante unos
// segundos GET /invoices/by-order responde 404 ("generándose"). Sondeamos suave
// mientras siga 404 y paramos en cuanto llega la factura (o se agota el margen).
// enabled: solo tiene sentido consultar cuando el pedido ya está pagado.
export function useInvoiceByOrder(
  orderId: string | undefined,
  options: { enabled: boolean }
) {
  return useQuery<InvoiceResponse>({
    queryKey: [INVOICE_BY_ORDER_KEY, orderId],
    queryFn: () => invoicesApi.getByOrder(orderId as string),
    enabled: options.enabled && !!orderId,
    // 404 no es un fallo definitivo: lo maneja refetchInterval. Otros errores
    // (500, red) sí reintentan un par de veces.
    retry: (failureCount, error) => !is404(error) && failureCount < 2,
    refetchInterval: (query) => {
      if (query.state.data) return false; // ya emitida → parar
      if (
        is404(query.state.error) &&
        query.state.fetchFailureCount < MAX_POLLS
      ) {
        return POLL_MS;
      }
      return false;
    },
  });
}

export function useDownloadInvoicePdf() {
  return useMutation({
    mutationFn: (invoice: Pick<InvoiceResponse, 'id' | 'number'>) =>
      invoicesApi.downloadPdf(invoice.id, `${invoice.number}.pdf`),
  });
}
