import { AxiosError } from 'axios';
import { Download, FileText, Loader2, RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/button';
import {
  useDownloadInvoicePdf,
  useInvoiceByOrder,
} from '@/features/orders/hooks/useInvoice';

function formatDate(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(iso));
}

// Sección "Factura" del detalle de pedido (fase 4). Solo se muestra cuando el
// pedido ya está pagado; la factura se emite async, así que contempla el estado
// "generándose" (404 con sondeo) de forma explícita: consistencia eventual.
export function InvoicePanel({ orderId }: { orderId: string }) {
  const {
    data: invoice,
    error,
    isLoading,
    refetch,
    isRefetching,
  } = useInvoiceByOrder(orderId, { enabled: true });
  const downloadPdf = useDownloadInvoicePdf();

  const generating =
    !invoice && error instanceof AxiosError && error.response?.status === 404;

  return (
    <div className="rounded-xl border bg-card p-4">
      <h2 className="mb-3 flex items-center gap-2 text-sm font-semibold">
        <FileText className="h-4 w-4" />
        Factura
      </h2>

      {isLoading || (generating && isRefetching) ? (
        <p className="flex items-center gap-2 text-sm text-muted-foreground">
          <Loader2 className="h-4 w-4 animate-spin" />
          Generando tu factura…
        </p>
      ) : generating ? (
        <div className="space-y-3 text-sm text-muted-foreground">
          <p>
            Tu factura se está generando. Suele tardar unos segundos tras el
            pago.
          </p>
          <Button
            variant="outline"
            size="sm"
            onClick={() => refetch()}
            disabled={isRefetching}
          >
            <RefreshCw className="mr-2 h-4 w-4" />
            Actualizar
          </Button>
        </div>
      ) : invoice ? (
        <div className="space-y-3">
          <dl className="space-y-1 text-sm">
            <div className="flex justify-between">
              <dt className="text-muted-foreground">Número</dt>
              <dd className="font-mono font-medium">{invoice.number}</dd>
            </div>
            <div className="flex justify-between">
              <dt className="text-muted-foreground">Fecha de emisión</dt>
              <dd>{formatDate(invoice.issuedAt)}</dd>
            </div>
            <div className="flex justify-between">
              <dt className="text-muted-foreground">Emisor</dt>
              <dd className="text-right">{invoice.seller.legalName}</dd>
            </div>
          </dl>

          <Button
            size="sm"
            className="w-full"
            onClick={() => downloadPdf.mutate(invoice)}
            disabled={downloadPdf.isPending}
          >
            {downloadPdf.isPending ? (
              <Loader2 className="mr-2 h-4 w-4 animate-spin" />
            ) : (
              <Download className="mr-2 h-4 w-4" />
            )}
            Descargar PDF
          </Button>

          {downloadPdf.isError && (
            <p className="text-xs text-destructive">
              No se pudo descargar el PDF. Inténtalo de nuevo.
            </p>
          )}
        </div>
      ) : (
        <p className="text-sm text-muted-foreground">
          La factura no está disponible.
        </p>
      )}
    </div>
  );
}
