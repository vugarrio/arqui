import type {
  CouponRejectedResponse,
  InsufficientStockResponse,
  ShippingAddressFormValues,
  UnpurchasableLinesResponse,
} from '@arqui/shared';
import { createFileRoute, Link, useNavigate } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { Loader2 } from 'lucide-react';
import { useState } from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { couponReasonMessage } from '@/features/cart/components/cart-coupon';
import { useCartQuery, useRemoveCartItem } from '@/features/cart/hooks/useCart';
import { ShippingAddressForm } from '@/features/checkout/components/shipping-address-form';
import { useCheckout } from '@/features/checkout/hooks/useCheckout';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

function isUnpurchasableLinesError(
  error: unknown
): error is AxiosError<UnpurchasableLinesResponse> {
  return (
    error instanceof AxiosError &&
    error.response?.status === 409 &&
    error.response.data?.code === 'UNPURCHASABLE_LINES'
  );
}

function isInsufficientStockError(
  error: unknown
): error is AxiosError<InsufficientStockResponse> {
  return (
    error instanceof AxiosError &&
    error.response?.status === 409 &&
    error.response.data?.code === 'INSUFFICIENT_STOCK'
  );
}

function isCouponRejectedError(
  error: unknown
): error is AxiosError<CouponRejectedResponse> {
  return (
    error instanceof AxiosError &&
    error.response?.status === 409 &&
    error.response.data?.code === 'COUPON_REJECTED'
  );
}

// Idempotency-Key generado una vez por "sesión de checkout": persiste entre
// reintentos del mismo formulario (network error, click doble) pero se
// renueva si el usuario quita líneas y reintenta desde cero.
function newIdempotencyKey(): string {
  return crypto.randomUUID();
}

function CheckoutPage() {
  const { data: cart, isLoading } = useCartQuery();
  const removeItem = useRemoveCartItem();
  const checkout = useCheckout();
  const navigate = useNavigate();
  const [idempotencyKey, setIdempotencyKey] = useState(newIdempotencyKey);
  const [blockingLines, setBlockingLines] = useState<
    UnpurchasableLinesResponse['lines']
  >([]);
  const [stockError, setStockError] =
    useState<InsufficientStockResponse | null>(null);

  if (isLoading) {
    return <p className="text-muted-foreground">Cargando checkout...</p>;
  }

  const lines = cart?.lines ?? [];

  if (lines.length === 0) {
    return (
      <div className="w-full max-w-xl text-center">
        <h1 className="text-2xl font-bold tracking-tight">
          Tu carrito está vacío
        </h1>
        <p className="mt-2 text-muted-foreground">
          Añade productos antes de pasar por caja.
        </p>
        <Button asChild className="mt-4">
          <Link to="/catalog">Ir al catálogo</Link>
        </Button>
      </div>
    );
  }

  // fullyDigital no vive en CartResponse (solo en OrderResponse tras crear el
  // pedido): lo derivamos aquí a partir del tipo de producto no estando
  // disponible en CartLine tampoco. Como el contrato de carrito no expone el
  // tipo de producto, pedimos siempre la dirección salvo que el backend
  // confirme más adelante que era innecesaria (422 no aplica a este caso).
  async function handleSubmit(values: ShippingAddressFormValues) {
    try {
      const order = await checkout.mutateAsync({
        data: { shippingAddress: values },
        idempotencyKey,
      });
      toast.success('Pedido creado. Ahora puedes pagarlo.');
      navigate({ to: '/orders/$orderId', params: { orderId: order.id } });
    } catch (error) {
      handleCheckoutError(error);
    }
  }

  function handleCheckoutError(error: unknown) {
    if (isUnpurchasableLinesError(error)) {
      setBlockingLines(error.response?.data.lines ?? []);
      toast.error('Hay productos que ya no están disponibles');
      return;
    }
    if (isInsufficientStockError(error)) {
      setStockError(error.response?.data ?? null);
      toast.error('No hay stock suficiente para completar el pedido');
      return;
    }
    if (isCouponRejectedError(error)) {
      // El canje se revalida en el checkout (I-19): si el cupón murió entre
      // el carrito y aquí, nada se crea — el cliente lo quita o corrige.
      const data = error.response?.data;
      toast.error(
        `${couponReasonMessage(data?.reason, data?.minimumRequired)}. Quita el cupón en el carrito o corrige el pedido.`
      );
      return;
    }
    toast.error('No se pudo completar el pedido. Inténtalo de nuevo.');
  }

  async function handleRemoveBlockingLine(productId: string) {
    await removeItem.mutateAsync([productId]);
    setBlockingLines((prev) => prev.filter((l) => l.productId !== productId));
    // Nuevo intento = nueva clave de idempotencia (el carrito cambió).
    setIdempotencyKey(newIdempotencyKey());
  }

  return (
    <div className="w-full max-w-3xl">
      <h1 className="mb-6 text-2xl font-bold tracking-tight">Checkout</h1>

      {blockingLines.length > 0 && (
        <div className="mb-6 rounded-md border border-destructive/30 bg-destructive/10 p-4">
          <p className="mb-3 text-sm font-medium text-destructive">
            Estas líneas ya no están disponibles y bloquean el pedido:
          </p>
          <ul className="space-y-2">
            {blockingLines.map((line) => (
              <li
                key={line.productId}
                className="flex items-center justify-between text-sm"
              >
                <span>
                  {line.name ?? 'Producto'} —{' '}
                  {line.reason === 'DISCONTINUED'
                    ? 'descatalogado'
                    : 'ya no existe'}
                </span>
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() => handleRemoveBlockingLine(line.productId)}
                >
                  Quitar y continuar
                </Button>
              </li>
            ))}
          </ul>
        </div>
      )}

      {stockError && (
        <div className="mb-6 rounded-md border border-destructive/30 bg-destructive/10 p-4 text-sm text-destructive">
          No hay stock suficiente ({stockError.available} disponibles). Ajusta
          la cantidad en el{' '}
          <Link to="/cart" className="underline">
            carrito
          </Link>{' '}
          e inténtalo de nuevo.
        </div>
      )}

      <div className="grid gap-6 sm:grid-cols-2">
        <div className="rounded-xl border bg-card p-4">
          <h2 className="mb-3 text-sm font-semibold">Resumen del pedido</h2>
          <ul className="space-y-2 text-sm">
            {lines.map((line) => (
              <li key={line.productId} className="flex justify-between">
                <span className="truncate pr-2">
                  {line.quantity}× {line.name}
                </span>
                <span className="shrink-0">
                  {formatMoney(line.lineTotal.amount, line.lineTotal.currency)}
                </span>
              </li>
            ))}
          </ul>
          {cart?.coupon?.status === 'APPLICABLE' &&
          cart.coupon.discountAmount &&
          cart.coupon.totalAfterDiscount ? (
            <div className="mt-4 space-y-1 border-t pt-3">
              <div className="flex justify-between text-sm text-muted-foreground">
                <span>Subtotal</span>
                <span>
                  {formatMoney(cart.total.amount, cart.total.currency)}
                </span>
              </div>
              <div className="flex justify-between text-sm text-green-700 dark:text-green-400">
                <span>Cupón {cart.coupon.code}</span>
                <span>
                  −
                  {formatMoney(
                    cart.coupon.discountAmount.amount,
                    cart.coupon.discountAmount.currency
                  )}
                </span>
              </div>
              <div className="flex justify-between text-base font-semibold">
                <span>Total</span>
                <span>
                  {formatMoney(
                    cart.coupon.totalAfterDiscount.amount,
                    cart.coupon.totalAfterDiscount.currency
                  )}
                </span>
              </div>
            </div>
          ) : (
            <div className="mt-4 flex justify-between border-t pt-3 text-base font-semibold">
              <span>Total</span>
              <span>
                {cart
                  ? formatMoney(cart.total.amount, cart.total.currency)
                  : '—'}
              </span>
            </div>
          )}
        </div>

        <div className="rounded-xl border bg-card p-4">
          <h2 className="mb-3 text-sm font-semibold">Dirección de envío</h2>
          <ShippingAddressForm
            submitting={checkout.isPending}
            onSubmit={handleSubmit}
          />
        </div>
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/checkout')({
  component: CheckoutPage,
  pendingComponent: () => (
    <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" />
  ),
});
