import type { PublishedProductResponse } from '@arqui/shared';
import { Link } from '@tanstack/react-router';
import { ImageOff } from 'lucide-react';
import { Card, CardContent, CardFooter } from '@/components/ui/card';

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
        <CardFooter className="px-4 pb-4">
          <span className="text-base font-semibold">
            {formatMoney(
              product.currentPrice.amount,
              product.currentPrice.currency
            )}
          </span>
        </CardFooter>
      </Card>
    </Link>
  );
}
