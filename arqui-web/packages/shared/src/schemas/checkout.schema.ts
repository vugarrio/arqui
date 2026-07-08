import { z } from 'zod';

// Alineado con ShippingAddress del contrato de order-ms. Se omite por
// completo en checkout si el carrito es 100% digital (fullyDigital=true).
export const shippingAddressSchema = z.object({
  recipient: z.string().min(1, 'El destinatario es obligatorio'),
  street: z.string().min(1, 'La calle es obligatoria'),
  line2: z.string().optional(),
  postalCode: z.string().min(1, 'El código postal es obligatorio'),
  city: z.string().min(1, 'La ciudad es obligatoria'),
  province: z.string().min(1, 'La provincia es obligatoria'),
  countryCode: z
    .string()
    .length(2, 'Usa el código ISO de 2 letras (ej. ES)')
    .toUpperCase(),
  phone: z.string().min(1, 'El teléfono es obligatorio'),
});

export type ShippingAddressFormValues = z.infer<typeof shippingAddressSchema>;
