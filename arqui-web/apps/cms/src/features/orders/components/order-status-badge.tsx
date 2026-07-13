import type { OrderStatus } from '@arqui/shared';
import { Badge } from '@/components/ui/badge';

const statusConfig: Record<OrderStatus, { label: string; className: string }> =
  {
    PENDING_PAYMENT: {
      label: 'Pendiente de pago',
      className:
        'bg-amber-100 text-amber-800 border-amber-200 hover:bg-amber-100',
    },
    PAID: {
      label: 'Pagado',
      className: 'bg-sky-100 text-sky-800 border-sky-200 hover:bg-sky-100',
    },
    SHIPPED: {
      label: 'Enviado',
      className:
        'bg-indigo-100 text-indigo-800 border-indigo-200 hover:bg-indigo-100',
    },
    DELIVERED: {
      label: 'Entregado',
      className:
        'bg-emerald-100 text-emerald-800 border-emerald-200 hover:bg-emerald-100',
    },
    EXPIRED: {
      label: 'Expirado',
      className: 'bg-zinc-100 text-zinc-700 border-zinc-200 hover:bg-zinc-100',
    },
    PAYMENT_FAILED: {
      label: 'Pago fallido',
      className: 'bg-red-100 text-red-800 border-red-200 hover:bg-red-100',
    },
    CANCELLED: {
      label: 'Cancelado',
      className: 'bg-zinc-100 text-zinc-700 border-zinc-200 hover:bg-zinc-100',
    },
  };

interface OrderStatusBadgeProps {
  status: OrderStatus;
}

export function OrderStatusBadge({ status }: OrderStatusBadgeProps) {
  const config = statusConfig[status];
  return (
    <Badge variant="outline" className={config.className}>
      {config.label}
    </Badge>
  );
}
