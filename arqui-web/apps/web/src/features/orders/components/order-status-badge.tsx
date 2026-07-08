import type { OrderStatus } from '@arqui/shared';
import { Badge } from '@/components/ui/badge';

const STATUS_LABELS: Record<OrderStatus, string> = {
  PENDING_PAYMENT: 'Pendiente de pago',
  PAID: 'Pagado',
  SHIPPED: 'Enviado',
  DELIVERED: 'Entregado',
  EXPIRED: 'Caducado',
  PAYMENT_FAILED: 'Pago fallido',
  CANCELLED: 'Cancelado',
};

const STATUS_VARIANTS: Record<
  OrderStatus,
  'default' | 'secondary' | 'destructive' | 'outline'
> = {
  PENDING_PAYMENT: 'secondary',
  PAID: 'default',
  SHIPPED: 'default',
  DELIVERED: 'default',
  EXPIRED: 'destructive',
  PAYMENT_FAILED: 'destructive',
  CANCELLED: 'outline',
};

export function OrderStatusBadge({ status }: { status: OrderStatus }) {
  return (
    <Badge variant={STATUS_VARIANTS[status]}>{STATUS_LABELS[status]}</Badge>
  );
}
