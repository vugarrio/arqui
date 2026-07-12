import { z } from 'zod';

// Reglas I-21 del backend replicadas como UX (la frontera real es order-ms):
// PERCENT 1-90 entero; FIXED_AMOUNT exige mínimo de compra > valor (así el
// total neto nunca llega a 0); ventana desde < hasta.
export const createCouponSchema = z
  .object({
    code: z
      .string()
      .regex(
        /^[A-Za-z0-9][A-Za-z0-9_-]{2,29}$/,
        'De 3 a 30 caracteres: letras, números, guion y guion bajo'
      ),
    type: z.enum(['PERCENT', 'FIXED_AMOUNT']),
    value: z.coerce.number().positive('Debe ser mayor que 0'),
    minOrderAmount: z.coerce.number().positive().optional().or(z.literal('')),
    validFrom: z.string().min(1, 'Obligatorio'),
    validUntil: z.string().min(1, 'Obligatorio'),
    maxRedemptions: z.coerce
      .number()
      .int()
      .min(1, 'Mínimo 1 uso')
      .optional()
      .or(z.literal('')),
  })
  .refine(
    (v) =>
      v.type !== 'PERCENT' ||
      (Number.isInteger(v.value) && v.value >= 1 && v.value <= 90),
    {
      message: 'El porcentaje debe ser un entero entre 1 y 90',
      path: ['value'],
    }
  )
  .refine(
    (v) =>
      v.type !== 'FIXED_AMOUNT' ||
      (typeof v.minOrderAmount === 'number' && v.minOrderAmount > v.value),
    {
      message: 'Un cupón fijo exige compra mínima mayor que su valor',
      path: ['minOrderAmount'],
    }
  )
  .refine((v) => new Date(v.validFrom) < new Date(v.validUntil), {
    message: 'La fecha de fin debe ser posterior al inicio',
    path: ['validUntil'],
  });

export type CreateCouponFormValues = z.infer<typeof createCouponSchema>;
