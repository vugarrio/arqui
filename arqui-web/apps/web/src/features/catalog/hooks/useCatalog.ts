import type { GetPublishedProductsParams } from '@arqui/shared';
import { productsApi } from '@arqui/shared';
import { useQuery } from '@tanstack/react-query';

const CATALOG_KEY = 'catalog';
const CATALOG_PRODUCT_KEY = 'catalog-product';

// Catálogo público: GET /api/products/published (sin token) vía @arqui/shared.
export function usePublishedProductsQuery(params?: GetPublishedProductsParams) {
  return useQuery({
    queryKey: [CATALOG_KEY, params],
    queryFn: () => productsApi.getPublishedProducts(params),
    placeholderData: (prev) => prev,
  });
}

export function usePublishedProductQuery(idOrSku: string | undefined) {
  return useQuery({
    queryKey: [CATALOG_PRODUCT_KEY, idOrSku],
    queryFn: () => productsApi.getPublishedProduct(idOrSku as string),
    enabled: !!idOrSku,
    retry: false,
  });
}
