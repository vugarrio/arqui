import type { InvoiceResponse } from '@arqui/shared';
import { Download, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { useDownloadInvoicePdf } from '@/features/invoices/hooks/useInvoices';

interface InvoiceTableProps {
  invoices: InvoiceResponse[];
  loading: boolean;
  totalElements: number;
  currentPage: number;
  pageSize: number;
  onPageChange: (page: number) => void;
}

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', { style: 'currency', currency }).format(
    amount
  );
}

function formatDate(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(new Date(iso));
}

export function InvoiceTable({
  invoices,
  loading,
  totalElements,
  currentPage,
  pageSize,
  onPageChange,
}: InvoiceTableProps) {
  const totalPages = Math.ceil(totalElements / pageSize);
  const downloadPdf = useDownloadInvoicePdf();

  return (
    <div className="space-y-4">
      <div className="rounded-md border border-border">
        <Table>
          <TableHeader>
            <TableRow className="bg-muted/50 hover:bg-muted/50">
              <TableHead>Número</TableHead>
              <TableHead>Emisión</TableHead>
              <TableHead>Pedido</TableHead>
              <TableHead>Cupón</TableHead>
              <TableHead className="text-right">Total</TableHead>
              <TableHead className="text-right">PDF</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {loading ? (
              <TableRow>
                <TableCell
                  colSpan={6}
                  className="py-10 text-center text-muted-foreground"
                >
                  Cargando...
                </TableCell>
              </TableRow>
            ) : invoices.length === 0 ? (
              <TableRow>
                <TableCell
                  colSpan={6}
                  className="py-10 text-center text-muted-foreground"
                >
                  Todavía no hay facturas emitidas
                </TableCell>
              </TableRow>
            ) : (
              invoices.map((invoice) => {
                const downloading =
                  downloadPdf.isPending &&
                  downloadPdf.variables?.id === invoice.id;
                return (
                  <TableRow key={invoice.id} className="hover:bg-muted/30">
                    <TableCell className="font-mono text-sm font-medium">
                      {invoice.number}
                    </TableCell>
                    <TableCell className="text-xs text-muted-foreground">
                      {formatDate(invoice.issuedAt)}
                    </TableCell>
                    <TableCell className="font-mono text-xs text-muted-foreground">
                      {invoice.orderId.slice(0, 8)}
                    </TableCell>
                    <TableCell className="text-sm">
                      {invoice.discount ? (
                        <span className="text-green-700 dark:text-green-400">
                          {invoice.discount.code}
                        </span>
                      ) : (
                        <span className="text-muted-foreground">—</span>
                      )}
                    </TableCell>
                    <TableCell className="text-right font-medium">
                      {formatMoney(invoice.total, invoice.currency)}
                    </TableCell>
                    <TableCell className="text-right">
                      <Button
                        variant="outline"
                        size="sm"
                        onClick={() => downloadPdf.mutate(invoice)}
                        disabled={downloading}
                      >
                        {downloading ? (
                          <Loader2 className="h-4 w-4 animate-spin" />
                        ) : (
                          <Download className="h-4 w-4" />
                        )}
                      </Button>
                    </TableCell>
                  </TableRow>
                );
              })
            )}
          </TableBody>
        </Table>
      </div>

      {totalPages > 1 && (
        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span>
            Mostrando {currentPage * pageSize + 1}–
            {Math.min((currentPage + 1) * pageSize, totalElements)} de{' '}
            {totalElements} facturas
          </span>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={currentPage === 0}
              onClick={() => onPageChange(currentPage - 1)}
            >
              Anterior
            </Button>
            <span className="px-2 font-medium text-foreground">
              Página {currentPage + 1} de {totalPages}
            </span>
            <Button
              variant="outline"
              size="sm"
              disabled={currentPage >= totalPages - 1}
              onClick={() => onPageChange(currentPage + 1)}
            >
              Siguiente
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}
