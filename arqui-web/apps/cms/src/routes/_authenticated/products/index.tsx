import type {
  CreateProductRequest,
  GetProductsParams,
  ProductResponse,
  ProductStatus,
  ReceiveStockRequest,
} from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { useCallback, useMemo, useState } from 'react';
import { toast } from 'sonner';
import { ProductCreateDialog } from '@/features/products/components/product-create-dialog';
import { ProductTable } from '@/features/products/components/product-table';
import { ProductTableToolbar } from '@/features/products/components/product-table-toolbar';
import {
  useCreateProduct,
  useProductsQuery,
} from '@/features/products/hooks/useProducts';
import { StockReceiveDialog } from '@/features/stock/components/stock-receive-dialog';
import {
  useReceiveStock,
  useStockLevelsQuery,
} from '@/features/stock/hooks/useStock';

function ProductsPage() {
  const [params, setParams] = useState<GetProductsParams>({
    page: 0,
    size: 10,
  });
  const [createOpen, setCreateOpen] = useState(false);
  const [receiveFor, setReceiveFor] = useState<ProductResponse | null>(null);

  const { data: productsPage, isFetching } = useProductsQuery(params);
  const createProduct = useCreateProduct();
  const receiveStock = useReceiveStock();

  const products = useMemo(
    () => productsPage?.content ?? [],
    [productsPage?.content]
  );

  // El stock solo existe para físicos; pedimos la página entera de una vez.
  const physicalIds = useMemo(
    () => products.filter((p) => p.type === 'PHYSICAL').map((p) => p.id),
    [products]
  );
  const { data: stockLevels } = useStockLevelsQuery(physicalIds);

  async function onReceiveStock(data: ReceiveStockRequest) {
    if (!receiveFor) return;
    try {
      await receiveStock.mutateAsync({ productId: receiveFor.id, data });
      toast.success(`Entrada registrada en ${receiveFor.name}`);
      setReceiveFor(null);
    } catch (error) {
      if (error instanceof AxiosError && error.response?.status === 404) {
        toast.error(
          'El producto aún no tiene ficha de stock (borrador o digital).'
        );
      } else {
        toast.error('No se pudo registrar la entrada. Inténtalo de nuevo.');
      }
      throw error;
    }
  }

  async function onCreateProduct(data: CreateProductRequest) {
    try {
      const result = await createProduct.mutateAsync(data);
      if (result.masterdataWarnings.length > 0) {
        toast.warning(
          `Producto creado con avisos: ${result.masterdataWarnings.join('; ')}`
        );
      } else {
        toast.success('Producto creado en borrador');
      }
      setCreateOpen(false);
    } catch {
      toast.error('No se pudo crear el producto. Inténtalo de nuevo.');
      throw new Error('Create failed');
    }
  }

  const onSearch = useCallback((query: string) => {
    setParams((prev) => ({ ...prev, text: query || undefined, page: 0 }));
  }, []);

  const onPageChange = useCallback((page: number) => {
    setParams((prev) => ({ ...prev, page }));
  }, []);

  const onFilterStatus = useCallback((status: ProductStatus | null) => {
    setParams((prev) => ({ ...prev, status: status ?? undefined, page: 0 }));
  }, []);

  const onFilterCategory = useCallback((categoryId: string | null) => {
    setParams((prev) => ({
      ...prev,
      categoryId: categoryId ?? undefined,
      page: 0,
    }));
  }, []);

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Productos</h1>
        <p className="text-muted-foreground">
          Gestiona el catálogo: alta, edición, publicación, precio y baja.
        </p>
      </div>

      <div className="rounded-xl border border-border bg-background p-6 shadow-sm">
        <ProductTableToolbar
          onSearch={onSearch}
          onCreate={() => setCreateOpen(true)}
          onFilterStatus={onFilterStatus}
          onFilterCategory={onFilterCategory}
        />

        <ProductTable
          products={products}
          loading={isFetching}
          totalElements={productsPage?.totalElements ?? 0}
          currentPage={params.page ?? 0}
          pageSize={params.size ?? 10}
          onPageChange={onPageChange}
          stockLevels={stockLevels ?? new Map()}
          onReceiveStock={setReceiveFor}
        />
      </div>

      <ProductCreateDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        onSave={onCreateProduct}
        loading={createProduct.isPending}
      />

      <StockReceiveDialog
        open={receiveFor !== null}
        onOpenChange={(open) => !open && setReceiveFor(null)}
        productName={receiveFor?.name}
        onSave={onReceiveStock}
        loading={receiveStock.isPending}
      />
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/products/')({
  component: ProductsPage,
});
