import { z } from 'zod';

// Entrada de mercancía (UC-10): cantidad entera positiva y una referencia de
// albarán obligatoria para dejar el movimiento auditado (I-11). La frontera
// real es order-ms; esto es solo UX.
export const receiveStockSchema = z.object({
  quantity: z.coerce
    .number()
    .int('Debe ser un número entero')
    .min(1, 'Mínimo 1 unidad'),
  reference: z.string().trim().min(1, 'Indica el albarán o el motivo'),
});

export type ReceiveStockFormValues = z.infer<typeof receiveStockSchema>;
