import { createFileRoute, Link } from '@tanstack/react-router';
import { useState } from 'react';
import { OrderStatusBadge } from '@/features/orders/components/order-status-badge';
import { useOrdersQuery } from '@/features/orders/hooks/useOrders';

const PAGE_SIZE = 10;

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

function formatDate(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(iso));
}

function OrdersPage() {
  const [page, setPage] = useState(0);
  const { data, isFetching } = useOrdersQuery({ page, size: PAGE_SIZE });

  const orders = data?.content ?? [];
  const totalPages = data ? data.totalPages : 0;

  return (
    <div className="w-full max-w-3xl">
      <h1 className="mb-6 text-2xl font-bold tracking-tight">Mis pedidos</h1>

      {isFetching && orders.length === 0 ? (
        <p className="text-muted-foreground">Cargando pedidos...</p>
      ) : orders.length === 0 ? (
        <div className="rounded-xl border bg-card p-8 text-center text-muted-foreground">
          Todavía no has hecho ningún pedido.
        </div>
      ) : (
        <div className="divide-y rounded-xl border bg-card">
          {orders.map((order) => (
            <Link
              key={order.id}
              to="/orders/$orderId"
              params={{ orderId: order.id }}
              className="flex items-center justify-between gap-4 p-4 hover:bg-muted/50"
            >
              <div>
                <p className="text-sm font-medium">
                  Pedido #{order.id.slice(0, 8)}
                </p>
                <p className="text-xs text-muted-foreground">
                  {formatDate(order.createdAt)} · {order.itemCount}{' '}
                  {order.itemCount === 1 ? 'artículo' : 'artículos'}
                </p>
              </div>
              <div className="flex items-center gap-3">
                <span className="text-sm font-semibold">
                  {formatMoney(order.total.amount, order.total.currency)}
                </span>
                <OrderStatusBadge status={order.status} />
              </div>
            </Link>
          ))}
        </div>
      )}

      {totalPages > 1 && (
        <div className="mt-6 flex items-center justify-center gap-3 text-sm">
          <button
            type="button"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
            className="rounded-md border px-3 py-1 disabled:opacity-40"
          >
            Anterior
          </button>
          <span className="text-muted-foreground">
            Página {page + 1} de {totalPages}
          </span>
          <button
            type="button"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((p) => p + 1)}
            className="rounded-md border px-3 py-1 disabled:opacity-40"
          >
            Siguiente
          </button>
        </div>
      )}
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/orders/')({
  component: OrdersPage,
});
