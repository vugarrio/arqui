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

// --- Cupones (fase 4) ---

export type CouponRejectionReason =
  | 'NOT_FOUND'
  | 'INACTIVE'
  | 'NOT_YET_VALID'
  | 'EXPIRED'
  | 'EXHAUSTED'
  | 'ALREADY_USED'
  | 'MINIMUM_NOT_REACHED';

// Estimación VIVA del cupón anotado: se revalida en cada proyección del carrito.
// NOT_APPLICABLE no borra la anotación — el cliente decide (quitar o corregir).
export interface CartCoupon {
  code: string;
  status: 'APPLICABLE' | 'NOT_APPLICABLE';
  reason?: CouponRejectionReason | null;
  minimumRequired?: MoneyDto | null;
  discountAmount?: MoneyDto | null;
  totalAfterDiscount?: MoneyDto | null;
}

export interface ApplyCouponRequest {
  code: string;
}

export interface CartResponse {
  cartId: string;
  lines: CartLine[];
  total: MoneyDto; // BRUTO: el descuento estimado viaja en coupon
  coupon?: CartCoupon | null;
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

// Snapshot inmutable del cupón aplicado al pedido (solo viaja si hubo cupón).
export interface OrderDiscount {
  code: string;
  type: 'PERCENT' | 'FIXED_AMOUNT';
  value: number;
  amount: MoneyDto;
}

export interface OrderResponse {
  id: string;
  userId?: string; // dueño del pedido; siempre poblado (imprescindible en el backoffice)
  status: OrderStatus;
  createdAt: string;
  expiresAt?: string | null;
  total: MoneyDto; // NETO de descuento si hubo cupón
  taxTotal: MoneyDto;
  taxBreakdown: TaxBreakdownLine[];
  lines: OrderLine[];
  shippingAddress?: ShippingAddress | null;
  fullyDigital: boolean;
  paymentAttemptsUsed: number;
  paymentAttemptsMax: number;
  grossTotal?: MoneyDto | null;
  discount?: OrderDiscount | null;
}

export interface OrderSummary {
  id: string;
  userId?: string; // dueño del pedido; siempre poblado (imprescindible en el backoffice)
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

// --- Backoffice de pedidos (CMS, ROLE_ADMIN) ---

export interface GetAdminOrdersParams {
  status?: OrderStatus;
  page?: number;
  size?: number;
}

// --- Stock (CMS, ROLE_ADMIN) ---

export interface StockLevel {
  productId: string;
  onHand: number; // existencias físicas totales
  available: number; // disponible = onHand − reservas activas
}

export interface ReceiveStockRequest {
  quantity: number;
  reference: string; // albarán o motivo de la entrada (auditoría del movimiento)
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

export interface CouponRejectedResponse extends OrderErrorResponse {
  code: 'COUPON_REJECTED';
  reason: CouponRejectionReason;
  minimumRequired?: MoneyDto | null;
}

// --- Administración de cupones (CMS, ROLE_ADMIN) ---

export interface CreateCouponRequest {
  code: string;
  type: 'PERCENT' | 'FIXED_AMOUNT';
  value: number;
  minOrderAmount?: MoneyDto | null;
  validFrom: string;
  validUntil: string;
  maxRedemptions?: number | null;
}

export interface CouponResponse {
  id: string;
  code: string;
  type: 'PERCENT' | 'FIXED_AMOUNT';
  value: number;
  minOrderAmount?: MoneyDto | null;
  validFrom: string;
  validUntil: string;
  maxRedemptions?: number | null;
  active: boolean;
  activeRedemptions: number;
  remainingRedemptions?: number | null;
  createdAt: string;
}
