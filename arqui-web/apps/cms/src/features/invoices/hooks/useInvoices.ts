import type { GetInvoicesParams, InvoiceResponse } from '@arqui/shared';
import { invoicesApi } from '@arqui/shared';
import { useMutation, useQuery } from '@tanstack/react-query';

const INVOICES_KEY = 'admin-invoices';

// Listado paginado de facturas (CMS, ROLE_ADMIN): solo lectura — la factura es
// inmutable (I-3), no hay acciones de edición.
export function useInvoicesQuery(params?: GetInvoicesParams) {
  return useQuery({
    queryKey: [INVOICES_KEY, params],
    queryFn: () => invoicesApi.list(params),
    placeholderData: (prev) => prev,
  });
}

export function useDownloadInvoicePdf() {
  return useMutation({
    mutationFn: (invoice: Pick<InvoiceResponse, 'id' | 'number'>) =>
      invoicesApi.downloadPdf(invoice.id, `${invoice.number}.pdf`),
  });
}
