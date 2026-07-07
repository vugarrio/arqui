import { createFileRoute, Link } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { ImageOff } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { usePublishedProductQuery } from '@/features/catalog/hooks/useCatalog';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

function ProductDetailPage() {
  const { idOrSku } = Route.useParams();
  const { data: product, isLoading, error } = usePublishedProductQuery(idOrSku);

  const notFound =
    error instanceof AxiosError && error.response?.status === 404;

  if (isLoading) {
    return <p className="text-muted-foreground">Cargando producto...</p>;
  }

  if (notFound || !product) {
    return (
      <div className="w-full max-w-xl text-center">
        <h1 className="text-2xl font-bold tracking-tight">
          Producto no encontrado
        </h1>
        <p className="mt-2 text-muted-foreground">
          Puede que ya no esté disponible en el catálogo.
        </p>
        <Button asChild className="mt-4">
          <Link to="/catalog">Volver al catálogo</Link>
        </Button>
      </div>
    );
  }

  return (
    <div className="w-full max-w-3xl">
      <Link
        to="/catalog"
        className="text-sm text-muted-foreground hover:underline"
      >
        ← Volver al catálogo
      </Link>

      <div className="mt-4 grid gap-6 sm:grid-cols-2">
        <div className="flex aspect-square items-center justify-center rounded-xl border bg-muted">
          {product.mainImageUrl ? (
            <img
              src={product.mainImageUrl}
              alt={product.name}
              className="h-full w-full rounded-xl object-cover"
            />
          ) : (
            <ImageOff className="h-16 w-16 text-muted-foreground" />
          )}
        </div>

        <div className="flex flex-col gap-3">
          <h1 className="text-2xl font-bold tracking-tight">{product.name}</h1>
          <p className="text-sm text-muted-foreground">{product.sku}</p>
          <p className="text-2xl font-semibold">
            {formatMoney(
              product.currentPrice.amount,
              product.currentPrice.currency
            )}
          </p>
          {product.description && (
            <p className="text-sm leading-relaxed text-foreground/90">
              {product.description}
            </p>
          )}
        </div>
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_public/catalog/$idOrSku')({
  component: ProductDetailPage,
});
