import type {
  ChangePriceRequest,
  ProductErrorResponse,
  UpdateProductRequest,
} from '@arqui/shared';
import { createFileRoute, Link } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { useState } from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { DiscontinueProductDialog } from '@/features/products/components/discontinue-product-dialog';
import { PriceChangeDialog } from '@/features/products/components/price-change-dialog';
import { ProductEditForm } from '@/features/products/components/product-edit-form';
import { ProductIssuesAlert } from '@/features/products/components/product-issues-alert';
import { ProductStatusBadge } from '@/features/products/components/product-status-badge';
import {
  useChangePrice,
  useDiscontinueProduct,
  usePriceHistoryQuery,
  useProductQuery,
  usePublishProduct,
  useUpdateProduct,
} from '@/features/products/hooks/useProducts';

function extractMissing(error: unknown): string[] | null {
  if (error instanceof AxiosError) {
    const data = error.response?.data as ProductErrorResponse | undefined;
    if (data?.missing && data.missing.length > 0) return data.missing;
  }
  return null;
}

function ProductDetailPage() {
  const { productId } = Route.useParams();
  const { data: product, isLoading } = useProductQuery(productId);
  const { data: priceHistory = [], isFetching: historyLoading } =
    usePriceHistoryQuery(productId);

  const updateProduct = useUpdateProduct();
  const publishProduct = usePublishProduct();
  const changePrice = useChangePrice();
  const discontinueProduct = useDiscontinueProduct();

  const [publishMissing, setPublishMissing] = useState<string[]>([]);
  const [editMissing, setEditMissing] = useState<string[]>([]);
  const [priceDialogOpen, setPriceDialogOpen] = useState(false);
  const [discontinueOpen, setDiscontinueOpen] = useState(false);

  async function onSaveEdit(data: UpdateProductRequest) {
    if (!productId) return;
    setEditMissing([]);
    try {
      const result = await updateProduct.mutateAsync({ id: productId, data });
      if (result.masterdataWarnings.length > 0) {
        toast.warning(
          `Guardado con avisos: ${result.masterdataWarnings.join('; ')}`
        );
      } else {
        toast.success('Ficha actualizada correctamente');
      }
    } catch (error) {
      const missing = extractMissing(error);
      if (missing) {
        setEditMissing(missing);
        toast.error('El producto no cumple la completitud comercial');
      } else {
        toast.error('No se pudo guardar la ficha. Inténtalo de nuevo.');
      }
    }
  }

  async function onPublish() {
    if (!productId) return;
    setPublishMissing([]);
    try {
      await publishProduct.mutateAsync(productId);
      toast.success('Producto publicado');
    } catch (error) {
      const missing = extractMissing(error);
      if (missing) {
        setPublishMissing(missing);
        toast.error('El producto no se puede publicar todavía');
      } else {
        toast.error('No se pudo publicar el producto.');
      }
    }
  }

  async function onChangePrice(data: ChangePriceRequest) {
    if (!productId) return;
    try {
      await changePrice.mutateAsync({ id: productId, data });
      toast.success('Precio actualizado');
      setPriceDialogOpen(false);
    } catch {
      toast.error('No se pudo cambiar el precio. Inténtalo de nuevo.');
      throw new Error('Change price failed');
    }
  }

  async function onDiscontinue(reason?: string) {
    if (!productId) return;
    try {
      await discontinueProduct.mutateAsync({ id: productId, data: { reason } });
      toast.success('Producto descatalogado');
      setDiscontinueOpen(false);
    } catch {
      toast.error('No se pudo descatalogar el producto.');
    }
  }

  if (isLoading) {
    return <p className="text-muted-foreground">Cargando producto...</p>;
  }

  if (!product) {
    return <p className="text-muted-foreground">Producto no encontrado.</p>;
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <Link
            to="/products"
            className="text-sm text-muted-foreground hover:underline"
          >
            ← Volver a productos
          </Link>
          <div className="mt-1 flex items-center gap-3">
            <h1 className="text-2xl font-bold tracking-tight">
              {product.name}
            </h1>
            <ProductStatusBadge status={product.status} />
          </div>
          <p className="text-sm text-muted-foreground">{product.sku}</p>
        </div>

        {product.status !== 'DISCONTINUED' && (
          <div className="flex gap-2">
            {product.status === 'DRAFT' && (
              <Button onClick={onPublish} disabled={publishProduct.isPending}>
                {publishProduct.isPending ? 'Publicando...' : 'Publicar'}
              </Button>
            )}
            <Button variant="outline" onClick={() => setPriceDialogOpen(true)}>
              Cambiar precio
            </Button>
            {product.status === 'PUBLISHED' && (
              <Button
                variant="destructive"
                onClick={() => setDiscontinueOpen(true)}
              >
                Descatalogar
              </Button>
            )}
          </div>
        )}
      </div>

      <ProductIssuesAlert
        title="No se puede publicar: faltan datos"
        issues={publishMissing}
      />

      {product.status === 'DISCONTINUED' && (
        <ProductIssuesAlert
          title="Producto descatalogado (solo lectura)"
          issues={[
            product.discontinuedReason
              ? `Motivo: ${product.discontinuedReason}`
              : 'Sin motivo informado',
          ]}
          variant="default"
        />
      )}

      <Card>
        <CardHeader>
          <CardTitle>Ficha comercial</CardTitle>
        </CardHeader>
        <CardContent>
          <ProductIssuesAlert
            title="No se puede guardar: faltan datos"
            issues={editMissing}
          />
          <ProductEditForm
            product={product}
            onSave={onSaveEdit}
            loading={updateProduct.isPending}
          />
        </CardContent>
      </Card>

      <PriceChangeDialog
        open={priceDialogOpen}
        onOpenChange={setPriceDialogOpen}
        history={priceHistory}
        historyLoading={historyLoading}
        onSave={onChangePrice}
        loading={changePrice.isPending}
      />

      <DiscontinueProductDialog
        product={product}
        open={discontinueOpen}
        onOpenChange={setDiscontinueOpen}
        onConfirm={onDiscontinue}
        loading={discontinueProduct.isPending}
      />
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/products/$productId')({
  component: ProductDetailPage,
});
