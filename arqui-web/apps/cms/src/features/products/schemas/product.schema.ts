import { z } from 'zod';

// SKU: mayúsculas, dígitos y guiones, 3-40 caracteres, empieza por alfanumérico
// (mismo patrón que CreateProductRequest.sku en el OpenAPI de product-ms).
const skuPattern = /^[A-Z0-9][A-Z0-9-]{2,39}$/;

export const createProductSchema = z
  .object({
    sku: z
      .string()
      .min(1, 'El SKU es obligatorio')
      .regex(
        skuPattern,
        'Solo mayúsculas, dígitos y guiones, 3-40 caracteres, empieza por alfanumérico'
      ),
    name: z.string().min(1, 'El nombre es obligatorio').max(255),
    type: z.enum(['PHYSICAL', 'DIGITAL']),
    description: z.string().optional(),
    categoryId: z.string().min(1, 'La categoría es obligatoria'),
    brandId: z.string().min(1, 'La marca es obligatoria'),
    taxRateId: z.string().min(1, 'El tipo de IVA es obligatorio'),
    mainImageUrl: z.string().optional(),
    digitalAssetRef: z.string().optional(),
    initialPriceAmount: z
      .number({ message: 'El precio inicial es obligatorio' })
      .positive('El precio debe ser mayor que cero'),
  })
  .refine((data) => data.type !== 'DIGITAL' || !!data.digitalAssetRef?.trim(), {
    message: 'Un producto DIGITAL requiere referencia de artefacto de entrega',
    path: ['digitalAssetRef'],
  });

export const updateProductSchema = z.object({
  name: z.string().min(1, 'El nombre es obligatorio').max(255),
  description: z.string().optional(),
  mainImageUrl: z.string().optional(),
  categoryId: z.string().min(1, 'La categoría es obligatoria'),
  brandId: z.string().min(1, 'La marca es obligatoria'),
  taxRateId: z.string().min(1, 'El tipo de IVA es obligatorio'),
  digitalAssetRef: z.string().optional(),
});

export const changePriceSchema = z.object({
  amount: z
    .number({ message: 'El importe es obligatorio' })
    .positive('El importe debe ser mayor que cero'),
  currency: z.literal('EUR'),
  reason: z.string().min(1, 'El motivo es obligatorio'),
});

export const discontinueProductSchema = z.object({
  reason: z.string().optional(),
});

export type CreateProductFormValues = z.infer<typeof createProductSchema>;
export type UpdateProductFormValues = z.infer<typeof updateProductSchema>;
export type ChangePriceFormValues = z.infer<typeof changePriceSchema>;
export type DiscontinueProductFormValues = z.infer<
  typeof discontinueProductSchema
>;
