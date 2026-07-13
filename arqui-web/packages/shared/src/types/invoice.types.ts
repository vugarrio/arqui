// Formas alineadas con el contrato REST de billing-ms (fase 4):
// arqui-billing-ms/arqui-billing-ms-infrastructure/arqui-billing-ms-infrastructure-rest/src/main/resources/openapi/openapi.yaml
//
// A diferencia de order-ms, los importes viajan como number plano + un currency
// único en la cabecera (moneda única por factura, invariante del dominio I-4).

export interface InvoiceLineResponse {
  productId: string;
  sku: string;
  name: string;
  quantity: number;
  unitPrice: number;
}

export interface InvoiceTaxLine {
  ratePct: number;
  base: number;
  tax: number;
}

export interface InvoiceDiscount {
  code: string;
  type: 'PERCENT' | 'FIXED_AMOUNT';
  value: number;
  amount: number;
}

export interface InvoiceSeller {
  legalName: string;
  taxId: string;
  address: string;
}

export interface InvoiceResponse {
  id: string;
  number: string; // serie-correlativo, p. ej. "F2026-000123"
  orderId: string;
  issuedAt: string; // emisión de la factura (define la serie)
  paidAt: string; // pago del pedido (del evento OrderPaid)
  currency: string;
  total: number; // neto de descuento, IVA incluido (copia literal del evento)
  taxTotal: number;
  discount?: InvoiceDiscount | null;
  lines: InvoiceLineResponse[];
  taxBreakdown: InvoiceTaxLine[];
  seller: InvoiceSeller;
}

export interface InvoicePageResponse {
  content: InvoiceResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface GetInvoicesParams {
  page?: number;
  size?: number;
}
