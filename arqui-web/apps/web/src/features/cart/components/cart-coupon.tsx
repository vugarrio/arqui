import type { CartCoupon, CouponRejectionReason } from '@arqui/shared';
import { AxiosError } from 'axios';
import { Loader2, TicketPercent, X } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { useApplyCoupon, useRemoveCoupon } from '@/features/cart/hooks/useCart';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

// El backend devuelve el motivo de negocio (contrato COUPON_REJECTED / bloque
// coupon del carrito); aquí solo se traduce a texto — nunca se decide.
export function couponReasonMessage(
  reason: CouponRejectionReason | null | undefined,
  minimum?: { amount: number; currency: string } | null
): string {
  switch (reason) {
    case 'NOT_FOUND':
      return 'Ese cupón no existe';
    case 'INACTIVE':
      return 'Ese cupón ya no está activo';
    case 'NOT_YET_VALID':
      return 'Ese cupón aún no es válido';
    case 'EXPIRED':
      return 'Ese cupón ha caducado';
    case 'EXHAUSTED':
      return 'Ese cupón se ha agotado';
    case 'ALREADY_USED':
      return 'Ya has usado ese cupón';
    case 'MINIMUM_NOT_REACHED':
      return minimum
        ? `Ese cupón exige una compra mínima de ${formatMoney(minimum.amount, minimum.currency)}`
        : 'No llegas a la compra mínima del cupón';
    default:
      return 'No se pudo aplicar el cupón';
  }
}

interface CartCouponBoxProps {
  coupon: CartCoupon | null | undefined;
}

// Anotar/quitar cupón (UC-16/17). Si el cupón anotado dejó de valer, el
// backend lo señaliza (NOT_APPLICABLE) y aquí se muestra el motivo — nunca
// se borra en silencio: el cliente decide.
export function CartCouponBox({ coupon }: CartCouponBoxProps) {
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const applyCoupon = useApplyCoupon();
  const removeCoupon = useRemoveCoupon();

  async function handleApply() {
    if (!code.trim()) {
      return;
    }
    setError(null);
    try {
      await applyCoupon.mutateAsync([code.trim()]);
      setCode('');
    } catch (err) {
      if (err instanceof AxiosError && err.response?.data?.reason) {
        setError(
          couponReasonMessage(
            err.response.data.reason,
            err.response.data.minimumRequired
          )
        );
      } else {
        setError('No se pudo aplicar el cupón. Inténtalo de nuevo.');
      }
    }
  }

  async function handleRemove() {
    setError(null);
    await removeCoupon.mutateAsync([]);
  }

  if (coupon) {
    const applicable = coupon.status === 'APPLICABLE';
    return (
      <div className="mt-4 rounded-xl border bg-card p-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 text-sm">
            <TicketPercent className="h-4 w-4 text-muted-foreground" />
            <span className="font-medium">{coupon.code}</span>
            {applicable && coupon.discountAmount ? (
              <span className="text-green-700 dark:text-green-400">
                −
                {formatMoney(
                  coupon.discountAmount.amount,
                  coupon.discountAmount.currency
                )}
              </span>
            ) : (
              <span className="text-destructive">
                {couponReasonMessage(coupon.reason, coupon.minimumRequired)}
              </span>
            )}
          </div>
          <Button
            size="sm"
            variant="ghost"
            aria-label="Quitar cupón"
            disabled={removeCoupon.isPending}
            onClick={handleRemove}
          >
            {removeCoupon.isPending ? (
              <Loader2 className="h-4 w-4 animate-spin" />
            ) : (
              <X className="h-4 w-4" />
            )}
          </Button>
        </div>
      </div>
    );
  }

  return (
    <div className="mt-4 rounded-xl border bg-card p-4">
      <div className="flex gap-2">
        <Input
          value={code}
          placeholder="¿Tienes un cupón?"
          aria-label="Código de cupón"
          onChange={(e) => setCode(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && handleApply()}
        />
        <Button
          variant="outline"
          disabled={!code.trim() || applyCoupon.isPending}
          onClick={handleApply}
        >
          {applyCoupon.isPending ? (
            <Loader2 className="h-4 w-4 animate-spin" />
          ) : (
            'Aplicar'
          )}
        </Button>
      </div>
      {error && <p className="mt-2 text-sm text-destructive">{error}</p>}
    </div>
  );
}
