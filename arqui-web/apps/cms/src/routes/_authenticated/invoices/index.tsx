import type { GetInvoicesParams } from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { useCallback, useState } from 'react';
import { InvoiceTable } from '@/features/invoices/components/invoice-table';
import { useInvoicesQuery } from '@/features/invoices/hooks/useInvoices';

function InvoicesPage() {
  const [params, setParams] = useState<GetInvoicesParams>({
    page: 0,
    size: 20,
  });

  const { data: invoicesPage, isFetching } = useInvoicesQuery(params);

  const onPageChange = useCallback((page: number) => {
    setParams((prev) => ({ ...prev, page }));
  }, []);

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Facturas</h1>
        <p className="text-muted-foreground">
          Facturas emitidas de la tienda, ordenadas por fecha de emisión.
          Documento fiscal inmutable: solo consulta y descarga.
        </p>
      </div>

      <div className="rounded-xl border border-border bg-background p-6 shadow-sm">
        <InvoiceTable
          invoices={invoicesPage?.content ?? []}
          loading={isFetching}
          totalElements={invoicesPage?.totalElements ?? 0}
          currentPage={params.page ?? 0}
          pageSize={params.size ?? 20}
          onPageChange={onPageChange}
        />
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/invoices/')({
  component: InvoicesPage,
});
