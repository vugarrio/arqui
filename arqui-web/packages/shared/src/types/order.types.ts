// Formas alineadas con el contrato REST de order-ms (fase 2):
// arqui-order-ms/arqui-order-ms-infrastructure/src/main/resources/openapi/openapi.yaml

import type { MoneyDto, ProductType } from './product.types';

// --- Carrito ---

export interface CartLine {
  productId: string;
  sku: string;
  name: string;
  quantity: number;
  unitPrice: MoneyDto;
  lineTotal: MoneyDto;
  mainImageUrl?: string | null;
  purchasable: boolean;
}

export interface CartResponse {
  cartId: string;
  lines: CartLine[];
  total: MoneyDto;
}

export interface AddItemRequest {
  productId: string;
  quantity: number;
}

export interface ChangeQuantityRequest {
  quantity: number;
}

// --- Checkout / Pedidos ---

export interface ShippingAddress {
  recipient: string;
  street: string;
  line2?: string | null;
  postalCode: string;
  city: string;
  province: string;
  countryCode: string;
  phone: string;
}

export interface CheckoutRequest {
  shippingAddress?: ShippingAddress | null;
}

export type OrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'SHIPPED'
  | 'DELIVERED'
  | 'EXPIRED'
  | 'PAYMENT_FAILED'
  | 'CANCELLED';

export interface OrderLine {
  productId: string;
  sku: string;
  name: string;
  type: ProductType;
  quantity: number;
  unitPrice: MoneyDto;
  lineTotal: MoneyDto;
  taxRatePct: number;
  digitalAssetRef?: string | null;
}

export interface TaxBreakdownLine {
  ratePct: number;
  base: MoneyDto;
  tax: MoneyDto;
}

export interface OrderResponse {
  id: string;
  status: OrderStatus;
  createdAt: string;
  expiresAt?: string | null;
  total: MoneyDto;
  taxTotal: MoneyDto;
  taxBreakdown: TaxBreakdownLine[];
  lines: OrderLine[];
  shippingAddress?: ShippingAddress | null;
  fullyDigital: boolean;
  paymentAttemptsUsed: number;
  paymentAttemptsMax: number;
}

export interface OrderSummary {
  id: string;
  status: OrderStatus;
  createdAt: string;
  total: MoneyDto;
  itemCount: number;
}

export interface OrderPageResponse {
  content: OrderSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface GetOrdersParams {
  page?: number;
  size?: number;
}

export type PaymentStatus =
  | 'CREATED'
  | 'SUBMITTED'
  | 'AUTHORIZED'
  | 'REJECTED'
  | 'ABANDONED'
  | 'REFUNDED';

export interface PaymentStartedResponse {
  paymentIntentId: string;
  paymentStatus: PaymentStatus;
  orderStatus: OrderStatus;
  expiresAt?: string | null;
  attemptsUsed: number;
  attemptsMax: number;
}

// --- Errores de negocio (409) ---

export interface OrderErrorResponse {
  status: number;
  code: string;
  message: string;
  timestamp: string;
}

export type UnpurchasableReason = 'DISCONTINUED' | 'NOT_FOUND';

export interface UnpurchasableLine {
  productId: string;
  name?: string | null;
  reason: UnpurchasableReason;
}

export interface UnpurchasableLinesResponse extends OrderErrorResponse {
  code: 'UNPURCHASABLE_LINES';
  lines: UnpurchasableLine[];
}

export interface InsufficientStockResponse extends OrderErrorResponse {
  code: 'INSUFFICIENT_STOCK';
  productId: string;
  requested?: number;
  available: number;
}
