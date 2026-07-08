import type { OrderResponse } from '@arqui/shared';
import { Loader2 } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import {
  formatCountdown,
  useCountdown,
} from '@/features/orders/hooks/useCountdown';
import { useStartPayment } from '@/features/orders/hooks/useOrders';

interface PaymentPanelProps {
  order: OrderResponse;
}

// Pago asíncrono: el botón dispara POST /orders/{id}/payments (202) y el
// polling de useOrderQuery (en la página padre) recoge el desenlace cuando
// el banco mock resuelve el callback (~1s) y el pedido sale de
// PENDING_PAYMENT. Aquí solo pintamos cuenta atrás + intentos + acción.
//
// Nota: la página padre remonta este componente con
// key={order.paymentAttemptsUsed}, así que el estado de `startPayment` se
// "olvida" solo en cada intento nuevo (p. ej. tras un REJECTED recuperable
// que deja el pedido de nuevo en PENDING_PAYMENT) sin necesitar un efecto.
export function PaymentPanel({ order }: PaymentPanelProps) {
  const secondsLeft = useCountdown(order.expiresAt);
  const startPayment = useStartPayment(order.id);

  const expired = order.status === 'PENDING_PAYMENT' && secondsLeft <= 0;
  const attemptsLeft = order.paymentAttemptsMax - order.paymentAttemptsUsed;
  const canPay =
    order.status === 'PENDING_PAYMENT' && !expired && attemptsLeft > 0;

  function handlePay() {
    startPayment.mutate(undefined, {
      onError: () => toast.error('No se pudo iniciar el pago. Reintenta.'),
    });
  }

  if (order.status === 'PAID' || order.status === 'DELIVERED') {
    return (
      <div className="rounded-xl border border-green-600/30 bg-green-600/10 p-4 text-sm font-medium text-green-700 dark:text-green-400">
        Pago confirmado. ¡Gracias por tu compra!
      </div>
    );
  }

  if (order.status === 'PAYMENT_FAILED') {
    return (
      <div className="rounded-xl border border-destructive/30 bg-destructive/10 p-4 text-sm text-destructive">
        El pago no se pudo completar
        {attemptsLeft <= 0 ? ' (sin intentos restantes).' : '.'}
      </div>
    );
  }

  if (order.status === 'EXPIRED' || expired) {
    return (
      <div className="rounded-xl border border-destructive/30 bg-destructive/10 p-4 text-sm text-destructive">
        La ventana de pago ha caducado. El pedido ya no puede pagarse.
      </div>
    );
  }

  if (order.status !== 'PENDING_PAYMENT') {
    return null;
  }

  return (
    <div className="rounded-xl border bg-card p-4">
      <div className="mb-3 flex items-center justify-between">
        <span className="text-sm font-medium">Tiempo restante para pagar</span>
        <span className="font-mono text-lg font-bold tabular-nums">
          {formatCountdown(secondsLeft)}
        </span>
      </div>

      <p className="mb-4 text-xs text-muted-foreground">
        Intentos de pago: {order.paymentAttemptsUsed} /{' '}
        {order.paymentAttemptsMax}
      </p>

      {startPayment.data ? (
        <div className="flex items-center gap-2 text-sm text-muted-foreground">
          <Loader2 className="h-4 w-4 animate-spin" />
          Esperando confirmación del banco...
        </div>
      ) : (
        <Button
          className="w-full"
          disabled={!canPay || startPayment.isPending}
          onClick={handlePay}
        >
          {startPayment.isPending ? (
            <Loader2 className="h-4 w-4 animate-spin" />
          ) : order.paymentAttemptsUsed > 0 ? (
            'Reintentar pago'
          ) : (
            'Pagar ahora'
          )}
        </Button>
      )}
    </div>
  );
}
