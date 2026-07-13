import type { ReceiveStockRequest } from '@arqui/shared';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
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
import type { ReceiveStockFormValues } from '@/features/stock/schemas/stock.schema';
import { receiveStockSchema } from '@/features/stock/schemas/stock.schema';

interface StockReceiveDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  productName?: string;
  onSave: (data: ReceiveStockRequest) => Promise<void>;
  loading?: boolean;
}

export function StockReceiveDialog({
  open,
  onOpenChange,
  productName,
  onSave,
  loading = false,
}: StockReceiveDialogProps) {
  const form = useForm<ReceiveStockFormValues>({
    resolver: zodResolver(receiveStockSchema),
    defaultValues: { quantity: 1, reference: '' },
  });

  async function onSubmit(values: ReceiveStockFormValues) {
    await onSave({ quantity: values.quantity, reference: values.reference });
    form.reset();
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Recibir mercancía</DialogTitle>
          <DialogDescription>
            {productName
              ? `Suma existencias a «${productName}».`
              : 'Suma existencias al producto.'}{' '}
            Queda registrado como movimiento auditable.
          </DialogDescription>
        </DialogHeader>

        <Form {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
            <FormField
              control={form.control}
              name="quantity"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Cantidad</FormLabel>
                  <FormControl>
                    <Input type="number" step="1" min="1" {...field} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <FormField
              control={form.control}
              name="reference"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Albarán o motivo</FormLabel>
                  <FormControl>
                    <Input placeholder="ALB-2026-0042" {...field} />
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
                {loading ? 'Registrando…' : 'Registrar entrada'}
              </Button>
            </DialogFooter>
          </form>
        </Form>
      </DialogContent>
    </Dialog>
  );
}
