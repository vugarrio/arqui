import { createFileRoute, Link, useNavigate } from '@tanstack/react-router';
import { Loader2, ShoppingCart } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { CartCouponBox } from '@/features/cart/components/cart-coupon';
import { CartLineItem } from '@/features/cart/components/cart-line-item';
import { useCartQuery } from '@/features/cart/hooks/useCart';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

function CartPage() {
  const { data: cart, isLoading } = useCartQuery();
  const navigate = useNavigate();

  if (isLoading) {
    return <p className="text-muted-foreground">Cargando carrito...</p>;
  }

  const lines = cart?.lines ?? [];
  const hasUnpurchasable = lines.some((l) => !l.purchasable);

  if (lines.length === 0) {
    return (
      <div className="flex w-full max-w-xl flex-col items-center gap-4 py-12 text-center">
        <ShoppingCart className="h-12 w-12 text-muted-foreground" />
        <h1 className="text-2xl font-bold tracking-tight">
          Tu carrito está vacío
        </h1>
        <p className="text-muted-foreground">
          Añade productos desde el catálogo para empezar tu compra.
        </p>
        <Button asChild>
          <Link to="/catalog">Ir al catálogo</Link>
        </Button>
      </div>
    );
  }

  return (
    <div className="w-full max-w-3xl">
      <h1 className="mb-6 text-2xl font-bold tracking-tight">Tu carrito</h1>

      <div className="rounded-xl border bg-card px-4">
        {lines.map((line) => (
          <CartLineItem key={line.productId} line={line} />
        ))}
      </div>

      {hasUnpurchasable && (
        <p className="mt-4 rounded-md border border-destructive/30 bg-destructive/10 p-3 text-sm text-destructive">
          Hay productos que ya no están disponibles. Quítalos del carrito para
          poder continuar con la compra.
        </p>
      )}

      <CartCouponBox coupon={cart?.coupon} />

      <div className="mt-6 rounded-xl border bg-card p-4">
        {cart?.coupon?.status === 'APPLICABLE' &&
        cart.coupon.discountAmount &&
        cart.coupon.totalAfterDiscount ? (
          <div className="space-y-1">
            <div className="flex items-center justify-between text-sm text-muted-foreground">
              <span>Subtotal</span>
              <span>{formatMoney(cart.total.amount, cart.total.currency)}</span>
            </div>
            <div className="flex items-center justify-between text-sm text-green-700 dark:text-green-400">
              <span>Cupón {cart.coupon.code}</span>
              <span>
                −
                {formatMoney(
                  cart.coupon.discountAmount.amount,
                  cart.coupon.discountAmount.currency
                )}
              </span>
            </div>
            <div className="flex items-center justify-between border-t pt-2">
              <span className="text-lg font-semibold">Total</span>
              <span className="text-lg font-bold">
                {formatMoney(
                  cart.coupon.totalAfterDiscount.amount,
                  cart.coupon.totalAfterDiscount.currency
                )}
              </span>
            </div>
          </div>
        ) : (
          <div className="flex items-center justify-between">
            <span className="text-lg font-semibold">Total</span>
            <span className="text-lg font-bold">
              {cart ? formatMoney(cart.total.amount, cart.total.currency) : '—'}
            </span>
          </div>
        )}
      </div>

      <div className="mt-6 flex justify-end gap-3">
        <Button variant="outline" asChild>
          <Link to="/catalog">Seguir comprando</Link>
        </Button>
        <Button
          disabled={hasUnpurchasable}
          onClick={() => navigate({ to: '/checkout' })}
        >
          Continuar al checkout
        </Button>
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/cart')({
  component: CartPage,
  pendingComponent: () => (
    <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" />
  ),
});
