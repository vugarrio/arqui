import type { CreateCouponRequest } from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { AxiosError } from 'axios';
import { Plus } from 'lucide-react';
import { useState } from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { CouponCreateDialog } from '@/features/coupons/components/coupon-create-dialog';
import { CouponTable } from '@/features/coupons/components/coupon-table';
import {
  useCouponsQuery,
  useCreateCoupon,
  useDeactivateCoupon,
} from '@/features/coupons/hooks/useCoupons';

function CouponsPage() {
  const [createOpen, setCreateOpen] = useState(false);
  const { data: coupons, isFetching } = useCouponsQuery();
  const createCoupon = useCreateCoupon();
  const deactivateCoupon = useDeactivateCoupon();

  async function onCreateCoupon(data: CreateCouponRequest) {
    try {
      await createCoupon.mutateAsync(data);
      toast.success(`Cupón ${data.code.toUpperCase()} creado`);
      setCreateOpen(false);
    } catch (error) {
      if (
        error instanceof AxiosError &&
        error.response?.data?.code === 'COUPON_CODE_TAKEN'
      ) {
        toast.error('Ya existe un cupón con ese código');
      } else if (
        error instanceof AxiosError &&
        error.response?.status === 422
      ) {
        toast.error(
          error.response.data?.message ?? 'Datos del cupón inválidos'
        );
      } else {
        toast.error('No se pudo crear el cupón. Inténtalo de nuevo.');
      }
      throw error;
    }
  }

  async function onDeactivate(code: string) {
    try {
      await deactivateCoupon.mutateAsync(code);
      toast.success(`Cupón ${code} desactivado`);
    } catch {
      toast.error('No se pudo desactivar el cupón.');
    }
  }

  return (
    <div className="space-y-4">
      <div className="flex items-end justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Cupones</h1>
          <p className="text-muted-foreground">
            Promociones de la tienda: los cupones no se editan — crea, desactiva
            y crea otro.
          </p>
        </div>
        <Button onClick={() => setCreateOpen(true)}>
          <Plus className="mr-1 h-4 w-4" />
          Nuevo cupón
        </Button>
      </div>

      <div className="rounded-xl border border-border bg-background p-6 shadow-sm">
        <CouponTable
          coupons={coupons ?? []}
          loading={isFetching}
          onDeactivate={onDeactivate}
          deactivating={deactivateCoupon.isPending}
        />
      </div>

      <CouponCreateDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        onSave={onCreateCoupon}
        loading={createCoupon.isPending}
      />
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/coupons/')({
  component: CouponsPage,
});
