import { PRODUCT_CATEGORIES } from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { useState } from 'react';
import { ProductCard } from '@/features/catalog/components/product-card';
import { usePublishedProductsQuery } from '@/features/catalog/hooks/useCatalog';

const PAGE_SIZE = 12;

function CatalogPage() {
  const [page, setPage] = useState(0);
  const [categoryId, setCategoryId] = useState<string | null>(null);

  const { data, isFetching } = usePublishedProductsQuery({
    page,
    size: PAGE_SIZE,
    categoryId: categoryId ?? undefined,
  });

  const products = data?.content ?? [];
  const totalPages = data ? data.totalPages : 0;

  function handleCategoryChange(id: string | null) {
    setCategoryId(id);
    setPage(0);
  }

  return (
    <div className="w-full max-w-6xl">
      <div className="mb-6 text-center">
        <h1 className="text-3xl font-bold tracking-tight">Catálogo</h1>
        <p className="mt-1 text-muted-foreground">
          Descubre nuestros productos disponibles.
        </p>
      </div>

      <div className="mb-6 flex flex-wrap justify-center gap-2">
        <button
          type="button"
          onClick={() => handleCategoryChange(null)}
          className={`rounded-full border px-3 py-1 text-sm transition-colors ${
            categoryId === null
              ? 'border-primary bg-primary text-primary-foreground'
              : 'border-border bg-background hover:bg-muted'
          }`}
        >
          Todas
        </button>
        {PRODUCT_CATEGORIES.map((c) => (
          <button
            key={c.id}
            type="button"
            onClick={() => handleCategoryChange(c.id)}
            className={`rounded-full border px-3 py-1 text-sm transition-colors ${
              categoryId === c.id
                ? 'border-primary bg-primary text-primary-foreground'
                : 'border-border bg-background hover:bg-muted'
            }`}
          >
            {c.label}
          </button>
        ))}
      </div>

      {isFetching && products.length === 0 ? (
        <p className="text-center text-muted-foreground">
          Cargando productos...
        </p>
      ) : products.length === 0 ? (
        <p className="text-center text-muted-foreground">
          No hay productos disponibles todavía.
        </p>
      ) : (
        <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-4">
          {products.map((product) => (
            <ProductCard key={product.id} product={product} />
          ))}
        </div>
      )}

      {totalPages > 1 && (
        <div className="mt-6 flex items-center justify-center gap-3 text-sm">
          <button
            type="button"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
            className="rounded-md border px-3 py-1 disabled:opacity-40"
          >
            Anterior
          </button>
          <span className="text-muted-foreground">
            Página {page + 1} de {totalPages}
          </span>
          <button
            type="button"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((p) => p + 1)}
            className="rounded-md border px-3 py-1 disabled:opacity-40"
          >
            Siguiente
          </button>
        </div>
      )}
    </div>
  );
}

export const Route = createFileRoute('/_public/catalog/')({
  component: CatalogPage,
});
