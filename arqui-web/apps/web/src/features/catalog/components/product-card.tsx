import {
  type PublishedProductResponse,
  selectIsAuthenticated,
  useAuthStore,
} from '@arqui/shared';
import { Link, useNavigate } from '@tanstack/react-router';
import { ImageOff, Loader2, ShoppingCart } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardFooter } from '@/components/ui/card';
import { useAddCartItem } from '@/features/cart/hooks/useCart';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

interface ProductCardProps {
  product: PublishedProductResponse;
}

export function ProductCard({ product }: ProductCardProps) {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const navigate = useNavigate();
  const addItem = useAddCartItem();

  function handleAddToCart(e: React.MouseEvent) {
    e.preventDefault();
    e.stopPropagation();

    if (!isAuthenticated) {
      navigate({ to: '/' });
      return;
    }

    addItem.mutate([{ productId: product.id, quantity: 1 }], {
      onSuccess: () => toast.success(`${product.name} añadido al carrito`),
      onError: () => toast.error('No se pudo añadir el producto al carrito'),
    });
  }

  return (
    <Link
      to="/catalog/$idOrSku"
      params={{ idOrSku: product.sku }}
      className="block"
    >
      <Card className="h-full gap-3 overflow-hidden py-0 transition-shadow hover:shadow-md">
        <div className="flex aspect-square items-center justify-center bg-muted">
          {product.mainImageUrl ? (
            <img
              src={product.mainImageUrl}
              alt={product.name}
              className="h-full w-full object-cover"
            />
          ) : (
            <ImageOff className="h-10 w-10 text-muted-foreground" />
          )}
        </div>
        <CardContent className="px-4">
          <p className="line-clamp-2 text-sm font-medium">{product.name}</p>
        </CardContent>
        <CardFooter className="flex items-center justify-between px-4 pb-4">
          <span className="text-base font-semibold">
            {formatMoney(
              product.currentPrice.amount,
              product.currentPrice.currency
            )}
          </span>
          <Button
            size="sm"
            variant="outline"
            onClick={handleAddToCart}
            disabled={addItem.isPending}
            aria-label="Añadir al carrito"
          >
            {addItem.isPending ? (
              <Loader2 className="h-4 w-4 animate-spin" />
            ) : (
              <ShoppingCart className="h-4 w-4" />
            )}
          </Button>
        </CardFooter>
      </Card>
    </Link>
  );
}
