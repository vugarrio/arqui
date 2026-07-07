// Formas alineadas con el contrato REST de product-ms (fase 1):
// arqui-product-ms/arqui-product-ms-infrastructure/src/main/resources/openapi/openapi.yaml

export type ProductType = 'PHYSICAL' | 'DIGITAL';

export type ProductStatus = 'DRAFT' | 'PUBLISHED' | 'DISCONTINUED';

export interface MoneyDto {
  amount: number;
  currency: string;
}

export interface ProductResponse {
  id: string;
  sku: string;
  name: string;
  description?: string;
  type: ProductType;
  status: ProductStatus;
  publishedAt?: string;
  discontinuedAt?: string;
  discontinuedReason?: string;
  categoryId: string;
  brandId: string;
  taxRateId: string;
  mainImageUrl?: string;
  digitalAssetRef?: string;
  currentPrice: MoneyDto;
}

export interface ProductWithWarningsResponse {
  product: ProductResponse;
  masterdataWarnings: string[];
}

export interface PublishedProductResponse {
  id: string;
  sku: string;
  name: string;
  description?: string;
  type: ProductType;
  categoryId: string;
  brandId: string;
  taxRateId: string;
  mainImageUrl?: string;
  currentPrice: MoneyDto;
  publishedAt: string;
}

export interface PricePeriodResponse {
  price: MoneyDto;
  validFrom: string;
  validTo: string | null;
  reason: string;
  changedBy: string;
}

export interface ProductPageResponse {
  content: ProductResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface PublishedProductPageResponse {
  content: PublishedProductResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CreateProductRequest {
  sku: string;
  name: string;
  type: ProductType;
  description?: string;
  categoryId: string;
  brandId: string;
  taxRateId: string;
  mainImageUrl?: string;
  digitalAssetRef?: string;
  initialPriceAmount: number;
  initialPriceCurrency: string;
}

export interface UpdateProductRequest {
  name: string;
  description?: string;
  mainImageUrl?: string;
  categoryId: string;
  brandId: string;
  taxRateId: string;
  digitalAssetRef?: string;
}

export interface ChangePriceRequest {
  amount: number;
  currency: string;
  reason: string;
}

export interface DiscontinueProductRequest {
  reason?: string;
}

export interface GetProductsParams {
  status?: ProductStatus;
  categoryId?: string;
  text?: string;
  page?: number;
  size?: number;
}

export interface GetPublishedProductsParams {
  categoryId?: string;
  page?: number;
  size?: number;
}

/**
 * Error estándar de product-ms. El 422 de publicar/editar añade `missing`
 * con la lista de carencias de completitud (ProductNotPublishableResponse).
 */
export interface ProductErrorResponse {
  status: number;
  code: string;
  message: string;
  timestamp: string;
  missing?: string[];
}

// --- Masterdata fase 1 ---
// Sembrada en BD, sin endpoint propio todavía (ver docs/dependencies.md).
// Hardcodeada aquí a propósito: única fuente para CMS (selects de alta/edición)
// y para lo que necesite resolver un nombre a partir de un id opaco.

export interface MasterdataOption {
  id: string;
  label: string;
}

export const PRODUCT_CATEGORIES: MasterdataOption[] = [
  { id: 'cat-001', label: 'Periféricos' },
  { id: 'cat-002', label: 'Audio' },
  { id: 'cat-003', label: 'Software' },
];

export const PRODUCT_BRANDS: MasterdataOption[] = [
  { id: 'brand-001', label: 'KeyTron' },
  { id: 'brand-042', label: 'Auralis' },
  { id: 'brand-100', label: 'SoftWorks' },
];

export const PRODUCT_TAX_RATES: MasterdataOption[] = [
  { id: 'iva-general', label: 'IVA general' },
  { id: 'iva-reducido', label: 'IVA reducido' },
  { id: 'iva-superreducido', label: 'IVA superreducido' },
];
