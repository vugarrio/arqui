import { createFileRoute, Link } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { InvoicePanel } from '@/features/orders/components/invoice-panel';
import { OrderStatusBadge } from '@/features/orders/components/order-status-badge';
import { PaymentPanel } from '@/features/orders/components/payment-panel';
import { useOrderQuery } from '@/features/orders/hooks/useOrders';

// Estados en los que el pedido ya está cobrado: la factura existe (o se está
// emitiendo). Fuera de ellos no tiene sentido consultar billing-ms.
const INVOICED_STATUSES = ['PAID', 'SHIPPED', 'DELIVERED'];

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

function OrderDetailPage() {
  const { orderId } = Route.useParams();
  const { data: order, isLoading, error } = useOrderQuery(orderId);

  const notFound =
    error instanceof AxiosError && error.response?.status === 404;

  if (isLoading) {
    return <p className="text-muted-foreground">Cargando pedido...</p>;
  }

  if (notFound || !order) {
    return (
      <div className="w-full max-w-xl text-center">
        <h1 className="text-2xl font-bold tracking-tight">
          Pedido no encontrado
        </h1>
        <Button asChild className="mt-4">
          <Link to="/orders">Volver a mis pedidos</Link>
        </Button>
      </div>
    );
  }

  return (
    <div className="w-full max-w-3xl">
      <Link
        to="/orders"
        className="text-sm text-muted-foreground hover:underline"
      >
        ← Volver a mis pedidos
      </Link>

      <div className="mt-4 mb-6 flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">
            Pedido #{order.id.slice(0, 8)}
          </h1>
          <p className="text-sm text-muted-foreground">
            {formatDate(order.createdAt)}
          </p>
        </div>
        <OrderStatusBadge status={order.status} />
      </div>

      <div className="grid gap-6 sm:grid-cols-2">
        <div className="flex flex-col gap-6">
          <div className="rounded-xl border bg-card p-4">
            <h2 className="mb-3 text-sm font-semibold">Líneas del pedido</h2>
            <ul className="space-y-2 text-sm">
              {order.lines.map((line) => (
                <li key={line.productId} className="flex justify-between">
                  <span className="truncate pr-2">
                    {line.quantity}× {line.name}
                  </span>
                  <span className="shrink-0">
                    {formatMoney(
                      line.lineTotal.amount,
                      line.lineTotal.currency
                    )}
                  </span>
                </li>
              ))}
            </ul>

            <div className="mt-4 space-y-1 border-t pt-3 text-xs text-muted-foreground">
              {order.taxBreakdown.map((tb) => (
                <div key={tb.ratePct} className="flex justify-between">
                  <span>
                    IVA {tb.ratePct}% (base{' '}
                    {formatMoney(tb.base.amount, tb.base.currency)})
                  </span>
                  <span>{formatMoney(tb.tax.amount, tb.tax.currency)}</span>
                </div>
              ))}
            </div>

            {order.discount && order.grossTotal && (
              <div className="mt-3 space-y-1 border-t pt-3 text-sm">
                <div className="flex justify-between text-muted-foreground">
                  <span>Subtotal</span>
                  <span>
                    {formatMoney(
                      order.grossTotal.amount,
                      order.grossTotal.currency
                    )}
                  </span>
                </div>
                <div className="flex justify-between text-green-700 dark:text-green-400">
                  <span>Cupón {order.discount.code}</span>
                  <span>
                    −
                    {formatMoney(
                      order.discount.amount.amount,
                      order.discount.amount.currency
                    )}
                  </span>
                </div>
              </div>
            )}

            <div className="mt-3 flex justify-between border-t pt-3 text-base font-semibold">
              <span>Total</span>
              <span>
                {formatMoney(order.total.amount, order.total.currency)}
              </span>
            </div>
          </div>

          {order.shippingAddress && (
            <div className="rounded-xl border bg-card p-4">
              <h2 className="mb-3 text-sm font-semibold">Dirección de envío</h2>
              <p className="text-sm">{order.shippingAddress.recipient}</p>
              <p className="text-sm text-muted-foreground">
                {order.shippingAddress.street}
                {order.shippingAddress.line2
                  ? `, ${order.shippingAddress.line2}`
                  : ''}
              </p>
              <p className="text-sm text-muted-foreground">
                {order.shippingAddress.postalCode} {order.shippingAddress.city},{' '}
                {order.shippingAddress.province}
              </p>
              <p className="text-sm text-muted-foreground">
                {order.shippingAddress.countryCode} ·{' '}
                {order.shippingAddress.phone}
              </p>
            </div>
          )}

          {order.fullyDigital && order.status === 'PENDING_PAYMENT' && (
            <div className="rounded-xl border bg-card p-4 text-sm text-muted-foreground">
              Pedido 100% digital: se entrega automáticamente al confirmarse el
              pago.
            </div>
          )}

          {/* Entrega digital (fase 3): tras el pago, los digitalAssetRef son
              accionables aquí y en el email de confirmación. */}
          {['PAID', 'SHIPPED', 'DELIVERED'].includes(order.status) &&
            order.lines.some((line) => line.digitalAssetRef) && (
              <div className="rounded-xl border bg-card p-4">
                <h2 className="mb-3 text-sm font-semibold">Tus descargas</h2>
                <ul className="space-y-2 text-sm">
                  {order.lines
                    .filter((line) => line.digitalAssetRef)
                    .map((line) => (
                      <li key={line.productId}>
                        <a
                          href={line.digitalAssetRef ?? '#'}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="text-primary hover:underline"
                        >
                          {line.name}
                        </a>
                      </li>
                    ))}
                </ul>
                <p className="mt-2 text-xs text-muted-foreground">
                  También los tienes en tu email de confirmación.
                </p>
              </div>
            )}

          {INVOICED_STATUSES.includes(order.status) && (
            <InvoicePanel orderId={order.id} />
          )}
        </div>

        {/* key: fuerza remount al cambiar de intento de pago, así el panel
            "olvida" la mutación anterior sin necesitar un efecto de reset. */}
        <PaymentPanel key={order.paymentAttemptsUsed} order={order} />
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/orders/$orderId')({
  component: OrderDetailPage,
  pendingComponent: () => (
    <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" />
  ),
});
