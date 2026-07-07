import type {
  ChangePriceRequest,
  CreateProductRequest,
  DiscontinueProductRequest,
  GetProductsParams,
  GetPublishedProductsParams,
  PricePeriodResponse,
  ProductPageResponse,
  ProductResponse,
  ProductWithWarningsResponse,
  PublishedProductPageResponse,
  PublishedProductResponse,
  UpdateProductRequest,
} from '../types/product.types';
import api from './axios';

// Cliente de product-ms vía gateway (baseURL ya incluye /api, mismo axios que
// auth/users). Las operaciones de gestión requieren ROLE_ADMIN (el interceptor
// de `api` añade el Bearer si hay sesión); las de /published son públicas.
export const productsApi = {
  // --- CMS (ROLE_ADMIN) ---

  getProducts(params?: GetProductsParams) {
    return api
      .get<ProductPageResponse>('/products', { params })
      .then((r) => r.data);
  },

  // No existe GET /api/products/{id} en el contrato de product-ms (solo PUT
  // para esa ruta individual): la ficha del CMS se localiza dentro del
  // listado paginado. Usamos un size amplio para minimizar el caso de que el
  // producto quede fuera de la primera página al entrar por URL directa.
  async getProductById(id: string) {
    const page = await api
      .get<ProductPageResponse>('/products', { params: { size: 100 } })
      .then((r) => r.data);
    return page.content.find((p) => p.id === id);
  },

  createProduct(data: CreateProductRequest) {
    return api
      .post<ProductWithWarningsResponse>('/products', data)
      .then((r) => r.data);
  },

  updateProduct(id: string, data: UpdateProductRequest) {
    return api
      .put<ProductWithWarningsResponse>(`/products/${id}`, data)
      .then((r) => r.data);
  },

  publishProduct(id: string) {
    return api
      .post<ProductResponse>(`/products/${id}/publish`)
      .then((r) => r.data);
  },

  changePrice(id: string, data: ChangePriceRequest) {
    return api
      .post<ProductResponse>(`/products/${id}/price-changes`, data)
      .then((r) => r.data);
  },

  getPriceHistory(id: string) {
    return api
      .get<PricePeriodResponse[]>(`/products/${id}/price-changes`)
      .then((r) => r.data);
  },

  discontinueProduct(id: string, data?: DiscontinueProductRequest) {
    return api
      .post<ProductResponse>(`/products/${id}/discontinue`, data ?? {})
      .then((r) => r.data);
  },

  // --- Web pública (sin auth) ---

  getPublishedProducts(params?: GetPublishedProductsParams) {
    return api
      .get<PublishedProductPageResponse>('/products/published', { params })
      .then((r) => r.data);
  },

  getPublishedProduct(idOrSku: string) {
    return api
      .get<PublishedProductResponse>(`/products/published/${idOrSku}`)
      .then((r) => r.data);
  },
};
