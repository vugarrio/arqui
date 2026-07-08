import type { CartLine } from '@arqui/shared';
import { ImageOff, Loader2, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import {
  useChangeCartQuantity,
  useRemoveCartItem,
} from '@/features/cart/hooks/useCart';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

interface CartLineItemProps {
  line: CartLine;
}

export function CartLineItem({ line }: CartLineItemProps) {
  const changeQuantity = useChangeCartQuantity();
  const removeItem = useRemoveCartItem();

  function handleQuantityChange(next: number) {
    if (next < 1) return;
    changeQuantity.mutate([line.productId, next]);
  }

  const busy = changeQuantity.isPending || removeItem.isPending;

  return (
    <div
      className={`flex items-center gap-4 border-b py-4 last:border-b-0 ${
        !line.purchasable ? 'opacity-60' : ''
      }`}
    >
      <div className="flex h-16 w-16 shrink-0 items-center justify-center rounded-md bg-muted">
        {line.mainImageUrl ? (
          <img
            src={line.mainImageUrl}
            alt={line.name}
            className="h-full w-full rounded-md object-cover"
          />
        ) : (
          <ImageOff className="h-6 w-6 text-muted-foreground" />
        )}
      </div>

      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium">{line.name}</p>
        <p className="text-xs text-muted-foreground">{line.sku}</p>
        {!line.purchasable && (
          <p className="mt-1 text-xs font-medium text-destructive">
            Ya no está disponible — quítalo para poder continuar
          </p>
        )}
      </div>

      {line.purchasable && (
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="icon"
            className="h-7 w-7"
            disabled={busy || line.quantity <= 1}
            onClick={() => handleQuantityChange(line.quantity - 1)}
          >
            −
          </Button>
          <span className="w-6 text-center text-sm">{line.quantity}</span>
          <Button
            variant="outline"
            size="icon"
            className="h-7 w-7"
            disabled={busy}
            onClick={() => handleQuantityChange(line.quantity + 1)}
          >
            +
          </Button>
        </div>
      )}

      <span className="w-20 text-right text-sm font-semibold">
        {line.purchasable
          ? formatMoney(line.lineTotal.amount, line.lineTotal.currency)
          : '—'}
      </span>

      <Button
        variant="ghost"
        size="icon"
        className="h-7 w-7 text-muted-foreground hover:text-destructive"
        disabled={busy}
        onClick={() => removeItem.mutate([line.productId])}
        aria-label="Quitar del carrito"
      >
        {removeItem.isPending ? (
          <Loader2 className="h-4 w-4 animate-spin" />
        ) : (
          <Trash2 className="h-4 w-4" />
        )}
      </Button>
    </div>
  );
}
