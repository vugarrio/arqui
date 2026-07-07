import type {
  CreateProductRequest,
  GetProductsParams,
  ProductStatus,
} from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { useCallback, useState } from 'react';
import { toast } from 'sonner';
import { ProductCreateDialog } from '@/features/products/components/product-create-dialog';
import { ProductTable } from '@/features/products/components/product-table';
import { ProductTableToolbar } from '@/features/products/components/product-table-toolbar';
import {
  useCreateProduct,
  useProductsQuery,
} from '@/features/products/hooks/useProducts';

function ProductsPage() {
  const [params, setParams] = useState<GetProductsParams>({
    page: 0,
    size: 10,
  });
  const [createOpen, setCreateOpen] = useState(false);

  const { data: productsPage, isFetching } = useProductsQuery(params);
  const createProduct = useCreateProduct();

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
          products={productsPage?.content ?? []}
          loading={isFetching}
          totalElements={productsPage?.totalElements ?? 0}
          currentPage={params.page ?? 0}
          pageSize={params.size ?? 10}
          onPageChange={onPageChange}
        />
      </div>

      <ProductCreateDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        onSave={onCreateProduct}
        loading={createProduct.isPending}
      />
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/products/')({
  component: ProductsPage,
});
