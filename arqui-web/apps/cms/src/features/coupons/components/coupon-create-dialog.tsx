import type { CreateCouponRequest } from '@arqui/shared';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import type { CreateCouponFormValues } from '@/features/coupons/schemas/coupon.schema';
import { createCouponSchema } from '@/features/coupons/schemas/coupon.schema';

interface CouponCreateDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onSave: (data: CreateCouponRequest) => Promise<void>;
  loading?: boolean;
}

// Los cupones NO se editan (regla de negocio): solo alta y desactivación.
// Este formulario es la única mutación "rica" de la feature.
export function CouponCreateDialog({
  open,
  onOpenChange,
  onSave,
  loading = false,
}: CouponCreateDialogProps) {
  const form = useForm<CreateCouponFormValues>({
    resolver: zodResolver(createCouponSchema),
    defaultValues: {
      code: '',
      type: 'PERCENT',
      value: 10,
      minOrderAmount: '',
      validFrom: '',
      validUntil: '',
      maxRedemptions: '',
    },
  });

  const type = form.watch('type');

  async function onSubmit(values: CreateCouponFormValues) {
    const request: CreateCouponRequest = {
      code: values.code.toUpperCase(),
      type: values.type,
      value: values.value,
      minOrderAmount:
        typeof values.minOrderAmount === 'number'
          ? { amount: values.minOrderAmount, currency: 'EUR' }
          : null,
      validFrom: new Date(values.validFrom).toISOString(),
      validUntil: new Date(values.validUntil).toISOString(),
      maxRedemptions:
        typeof values.maxRedemptions === 'number'
          ? values.maxRedemptions
          : null,
    };
    await onSave(request);
    form.reset();
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Nuevo cupón</DialogTitle>
        </DialogHeader>

        <Form {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
            <FormField
              control={form.control}
              name="code"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Código</FormLabel>
                  <FormControl>
                    <Input
                      placeholder="VERANO10"
                      autoCapitalize="characters"
                      {...field}
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <div className="grid grid-cols-2 gap-4">
              <FormField
                control={form.control}
                name="type"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Tipo</FormLabel>
                    <Select onValueChange={field.onChange} value={field.value}>
                      <FormControl>
                        <SelectTrigger>
                          <SelectValue />
                        </SelectTrigger>
                      </FormControl>
                      <SelectContent>
                        <SelectItem value="PERCENT">Porcentaje (%)</SelectItem>
                        <SelectItem value="FIXED_AMOUNT">
                          Importe fijo (€)
                        </SelectItem>
                      </SelectContent>
                    </Select>
                    <FormMessage />
                  </FormItem>
                )}
              />

              <FormField
                control={form.control}
                name="value"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>
                      {type === 'PERCENT'
                        ? 'Descuento (1-90 %)'
                        : 'Importe (€)'}
                    </FormLabel>
                    <FormControl>
                      <Input
                        type="number"
                        step={type === 'PERCENT' ? '1' : '0.01'}
                        {...field}
                      />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>

            <FormField
              control={form.control}
              name="minOrderAmount"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>
                    Compra mínima (€)
                    {type === 'FIXED_AMOUNT'
                      ? ' — obligatoria y mayor que el importe'
                      : ' — opcional'}
                  </FormLabel>
                  <FormControl>
                    <Input type="number" step="0.01" {...field} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <div className="grid grid-cols-2 gap-4">
              <FormField
                control={form.control}
                name="validFrom"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Válido desde</FormLabel>
                    <FormControl>
                      <Input type="datetime-local" {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />

              <FormField
                control={form.control}
                name="validUntil"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Válido hasta</FormLabel>
                    <FormControl>
                      <Input type="datetime-local" {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>

            <FormField
              control={form.control}
              name="maxRedemptions"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Límite de usos — vacío = ilimitado</FormLabel>
                  <FormControl>
                    <Input type="number" step="1" min="1" {...field} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => onOpenChange(false)}
              >
                Cancelar
              </Button>
              <Button type="submit" disabled={loading}>
                {loading ? 'Creando…' : 'Crear cupón'}
              </Button>
            </DialogFooter>
          </form>
        </Form>
      </DialogContent>
    </Dialog>
  );
}
