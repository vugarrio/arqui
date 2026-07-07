import type {
  ChangePriceRequest,
  CreateProductRequest,
  DiscontinueProductRequest,
  GetProductsParams,
  UpdateProductRequest,
} from '@arqui/shared';
import { productsApi } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

const PRODUCTS_KEY = 'products';
const PRODUCT_KEY = 'product';
const PRICE_HISTORY_KEY = 'price-history';

export function useProductsQuery(params?: GetProductsParams) {
  return useQuery({
    queryKey: [PRODUCTS_KEY, params],
    queryFn: () => productsApi.getProducts(params),
    placeholderData: (prev) => prev,
  });
}

export function useProductQuery(id: string | undefined) {
  return useQuery({
    queryKey: [PRODUCT_KEY, id],
    queryFn: () => productsApi.getProductById(id as string),
    enabled: !!id,
  });
}

export function usePriceHistoryQuery(id: string | undefined) {
  return useQuery({
    queryKey: [PRICE_HISTORY_KEY, id],
    queryFn: () => productsApi.getPriceHistory(id as string),
    enabled: !!id,
  });
}

export function useCreateProduct() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: CreateProductRequest) => productsApi.createProduct(data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [PRODUCTS_KEY] });
    },
  });
}

export function useUpdateProduct() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: UpdateProductRequest }) =>
      productsApi.updateProduct(id, data),
    onSuccess: (_, { id }) => {
      queryClient.invalidateQueries({ queryKey: [PRODUCTS_KEY] });
      queryClient.invalidateQueries({ queryKey: [PRODUCT_KEY, id] });
    },
  });
}

export function usePublishProduct() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => productsApi.publishProduct(id),
    onSuccess: (_, id) => {
      queryClient.invalidateQueries({ queryKey: [PRODUCTS_KEY] });
      queryClient.invalidateQueries({ queryKey: [PRODUCT_KEY, id] });
    },
  });
}

export function useChangePrice() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: ChangePriceRequest }) =>
      productsApi.changePrice(id, data),
    onSuccess: (_, { id }) => {
      queryClient.invalidateQueries({ queryKey: [PRODUCTS_KEY] });
      queryClient.invalidateQueries({ queryKey: [PRODUCT_KEY, id] });
      queryClient.invalidateQueries({ queryKey: [PRICE_HISTORY_KEY, id] });
    },
  });
}

export function useDiscontinueProduct() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      id,
      data,
    }: {
      id: string;
      data?: DiscontinueProductRequest;
    }) => productsApi.discontinueProduct(id, data),
    onSuccess: (_, { id }) => {
      queryClient.invalidateQueries({ queryKey: [PRODUCTS_KEY] });
      queryClient.invalidateQueries({ queryKey: [PRODUCT_KEY, id] });
    },
  });
}
