import type { ChangePriceRequest, PricePeriodResponse } from '@arqui/shared';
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
import { Textarea } from '@/components/ui/textarea';
import type { ChangePriceFormValues } from '@/features/products/schemas/product.schema';
import { changePriceSchema } from '@/features/products/schemas/product.schema';

interface PriceChangeDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  history: PricePeriodResponse[];
  historyLoading?: boolean;
  onSave: (data: ChangePriceRequest) => Promise<void>;
  loading?: boolean;
}

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

function formatDate(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(new Date(iso));
}

export function PriceChangeDialog({
  open,
  onOpenChange,
  history,
  historyLoading,
  onSave,
  loading = false,
}: PriceChangeDialogProps) {
  const form = useForm<ChangePriceFormValues>({
    resolver: zodResolver(changePriceSchema),
    defaultValues: { amount: undefined, currency: 'EUR', reason: '' },
  });

  async function onSubmit(values: ChangePriceFormValues) {
    await onSave(values);
    form.reset({ amount: undefined, currency: 'EUR', reason: '' });
  }

  function handleOpenChange(next: boolean) {
    if (!next) form.reset({ amount: undefined, currency: 'EUR', reason: '' });
    onOpenChange(next);
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-lg max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Cambiar precio</DialogTitle>
        </DialogHeader>

        <Form {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
            <FormField
              control={form.control}
              name="amount"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Nuevo importe (EUR) *</FormLabel>
                  <FormControl>
                    <Input
                      type="number"
                      step="0.01"
                      min="0"
                      value={field.value ?? ''}
                      onChange={(e) =>
                        field.onChange(
                          e.target.value === ''
                            ? undefined
                            : Number(e.target.value)
                        )
                      }
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />
            <FormField
              control={form.control}
              name="reason"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Motivo *</FormLabel>
                  <FormControl>
                    <Textarea rows={2} {...field} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => handleOpenChange(false)}
                disabled={loading}
              >
                Cancelar
              </Button>
              <Button type="submit" disabled={loading}>
                {loading ? 'Guardando...' : 'Aplicar cambio'}
              </Button>
            </DialogFooter>
          </form>
        </Form>

        <div className="border-t pt-4">
          <h3 className="mb-2 text-sm font-semibold">Historial de precios</h3>
          {historyLoading ? (
            <p className="text-sm text-muted-foreground">
              Cargando historial...
            </p>
          ) : history.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              Sin cambios registrados.
            </p>
          ) : (
            <ul className="space-y-2 text-sm">
              {history.map((period) => (
                <li
                  key={`${period.validFrom}-${period.changedBy}`}
                  className="rounded-md border border-border p-2"
                >
                  <div className="flex items-center justify-between">
                    <span className="font-medium">
                      {formatMoney(period.price.amount, period.price.currency)}
                    </span>
                    <span className="text-xs text-muted-foreground">
                      {period.validTo === null
                        ? 'Vigente'
                        : `hasta ${formatDate(period.validTo)}`}
                    </span>
                  </div>
                  <p className="text-xs text-muted-foreground">
                    Desde {formatDate(period.validFrom)} · {period.reason} ·{' '}
                    {period.changedBy}
                  </p>
                </li>
              ))}
            </ul>
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
}
