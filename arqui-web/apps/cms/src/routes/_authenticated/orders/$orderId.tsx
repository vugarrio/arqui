import type { MoneyDto, OrderResponse } from '@arqui/shared';
import { createFileRoute, Link } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { toast } from 'sonner';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/components/ui/alert-dialog';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { OrderStatusBadge } from '@/features/orders/components/order-status-badge';
import {
  useAdminOrderQuery,
  useDeliverOrder,
  useShipOrder,
} from '@/features/orders/hooks/useAdminOrders';

function formatMoney(money: MoneyDto): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency: money.currency,
  }).format(money.amount);
}

function formatDate(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(iso));
}

function conflictMessage(error: unknown, fallback: string): string {
  if (error instanceof AxiosError && error.response?.status === 409) {
    return 'El pedido cambió de estado; recarga la página e inténtalo de nuevo.';
  }
  return fallback;
}

function OrderDetailPage() {
  const { orderId } = Route.useParams();
  const { data: order, isLoading } = useAdminOrderQuery(orderId);
  const shipOrder = useShipOrder();
  const deliverOrder = useDeliverOrder();

  async function onShip() {
    try {
      await shipOrder.mutateAsync(orderId);
      toast.success('Pedido marcado como enviado');
    } catch (error) {
      toast.error(conflictMessage(error, 'No se pudo marcar el envío.'));
    }
  }

  async function onDeliver() {
    try {
      await deliverOrder.mutateAsync(orderId);
      toast.success('Pedido marcado como entregado');
    } catch (error) {
      toast.error(conflictMessage(error, 'No se pudo marcar la entrega.'));
    }
  }

  if (isLoading) {
    return <p className="text-muted-foreground">Cargando pedido...</p>;
  }

  if (!order) {
    return <p className="text-muted-foreground">Pedido no encontrado.</p>;
  }

  const canShip = order.status === 'PAID' && !order.fullyDigital;
  const canDeliver = order.status === 'SHIPPED';

  return (
    <div className="space-y-4">
      <div className="flex items-start justify-between">
        <div>
          <Link
            to="/orders"
            className="text-sm text-muted-foreground hover:underline"
          >
            ← Volver a pedidos
          </Link>
          <div className="mt-1 flex items-center gap-3">
            <h1 className="font-mono text-2xl font-bold tracking-tight">
              {order.id.slice(0, 8)}
            </h1>
            <OrderStatusBadge status={order.status} />
          </div>
          <p className="text-sm text-muted-foreground">
            {formatDate(order.createdAt)}
            {order.userId ? ` · Cliente ${order.userId.slice(0, 8)}` : ''}
          </p>
        </div>

        <div className="flex gap-2">
          {canShip && (
            <TransitionButton
              label="Marcar enviado"
              title="¿Marcar el pedido como enviado?"
              description="Pasa de Pagado a Enviado. Hazlo cuando el paquete salga del almacén."
              onConfirm={onShip}
              loading={shipOrder.isPending}
            />
          )}
          {canDeliver && (
            <TransitionButton
              label="Marcar entregado"
              title="¿Marcar el pedido como entregado?"
              description="Pasa de Enviado a Entregado. Es el estado final del pedido."
              onConfirm={onDeliver}
              loading={deliverOrder.isPending}
            />
          )}
        </div>
      </div>

      <OrderLinesCard order={order} />
      <OrderTotalsCard order={order} />
      <ShippingCard order={order} />
      <PaymentCard order={order} />
    </div>
  );
}

interface TransitionButtonProps {
  label: string;
  title: string;
  description: string;
  onConfirm: () => void;
  loading: boolean;
}

function TransitionButton({
  label,
  title,
  description,
  onConfirm,
  loading,
}: TransitionButtonProps) {
  return (
    <AlertDialog>
      <AlertDialogTrigger asChild>
        <Button disabled={loading}>{label}</Button>
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{description}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel>Cancelar</AlertDialogCancel>
          <AlertDialogAction onClick={onConfirm}>Confirmar</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

function OrderLinesCard({ order }: { order: OrderResponse }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Líneas del pedido</CardTitle>
      </CardHeader>
      <CardContent>
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Producto</TableHead>
              <TableHead>Tipo</TableHead>
              <TableHead className="text-right">Cantidad</TableHead>
              <TableHead className="text-right">Precio</TableHead>
              <TableHead className="text-right">Total</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {order.lines.map((line) => (
              <TableRow key={line.productId}>
                <TableCell>
                  <span className="font-medium">{line.name}</span>
                  <span className="block font-mono text-xs text-muted-foreground">
                    {line.sku}
                  </span>
                </TableCell>
                <TableCell className="text-sm text-muted-foreground">
                  {line.type === 'DIGITAL' ? 'Digital' : 'Físico'}
                </TableCell>
                <TableCell className="text-right">{line.quantity}</TableCell>
                <TableCell className="text-right">
                  {formatMoney(line.unitPrice)}
                </TableCell>
                <TableCell className="text-right font-medium">
                  {formatMoney(line.lineTotal)}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </CardContent>
    </Card>
  );
}

function OrderTotalsCard({ order }: { order: OrderResponse }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Totales</CardTitle>
      </CardHeader>
      <CardContent className="space-y-1.5 text-sm">
        {order.discount && order.grossTotal && (
          <>
            <Row
              label="Subtotal (bruto)"
              value={formatMoney(order.grossTotal)}
            />
            <Row
              label={`Descuento (${order.discount.code})`}
              value={`− ${formatMoney(order.discount.amount)}`}
            />
          </>
        )}
        {order.taxBreakdown.map((tax) => (
          <Row
            key={tax.ratePct}
            label={`IVA ${tax.ratePct} % (base ${formatMoney(tax.base)})`}
            value={formatMoney(tax.tax)}
            muted
          />
        ))}
        <div className="mt-2 flex items-center justify-between border-t border-border pt-2 text-base font-semibold">
          <span>Total</span>
          <span>{formatMoney(order.total)}</span>
        </div>
      </CardContent>
    </Card>
  );
}

function Row({
  label,
  value,
  muted = false,
}: {
  label: string;
  value: string;
  muted?: boolean;
}) {
  return (
    <div
      className={`flex items-center justify-between ${
        muted ? 'text-muted-foreground' : ''
      }`}
    >
      <span>{label}</span>
      <span>{value}</span>
    </div>
  );
}

function ShippingCard({ order }: { order: OrderResponse }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Envío</CardTitle>
      </CardHeader>
      <CardContent className="text-sm">
        {order.shippingAddress ? (
          <address className="not-italic leading-relaxed">
            <span className="font-medium">
              {order.shippingAddress.recipient}
            </span>
            <br />
            {order.shippingAddress.street}
            {order.shippingAddress.line2
              ? `, ${order.shippingAddress.line2}`
              : ''}
            <br />
            {order.shippingAddress.postalCode} {order.shippingAddress.city} (
            {order.shippingAddress.province}),{' '}
            {order.shippingAddress.countryCode}
            <br />
            {order.shippingAddress.phone}
          </address>
        ) : (
          <p className="text-muted-foreground">
            Pedido 100 % digital — sin dirección de envío (entrega directa al
            pagar).
          </p>
        )}
      </CardContent>
    </Card>
  );
}

function PaymentCard({ order }: { order: OrderResponse }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Pago</CardTitle>
      </CardHeader>
      <CardContent className="text-sm text-muted-foreground">
        Intentos de pago: {order.paymentAttemptsUsed} de{' '}
        {order.paymentAttemptsMax}
      </CardContent>
    </Card>
  );
}

export const Route = createFileRoute('/_authenticated/orders/$orderId')({
  component: OrderDetailPage,
});
