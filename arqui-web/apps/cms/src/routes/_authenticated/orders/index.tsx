import type { GetAdminOrdersParams, OrderStatus } from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { useCallback, useState } from 'react';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import { OrderTable } from '@/features/orders/components/order-table';
import { useAdminOrdersQuery } from '@/features/orders/hooks/useAdminOrders';

const ALL_VALUE = '__all__';

const STATUS_OPTIONS: Array<{ value: OrderStatus; label: string }> = [
  { value: 'PENDING_PAYMENT', label: 'Pendiente de pago' },
  { value: 'PAID', label: 'Pagado' },
  { value: 'SHIPPED', label: 'Enviado' },
  { value: 'DELIVERED', label: 'Entregado' },
  { value: 'EXPIRED', label: 'Expirado' },
  { value: 'PAYMENT_FAILED', label: 'Pago fallido' },
  { value: 'CANCELLED', label: 'Cancelado' },
];

function OrdersPage() {
  const [params, setParams] = useState<GetAdminOrdersParams>({
    page: 0,
    size: 20,
  });

  const { data: ordersPage, isFetching } = useAdminOrdersQuery(params);

  const onFilterStatus = useCallback((status: OrderStatus | null) => {
    setParams((prev) => ({ ...prev, status: status ?? undefined, page: 0 }));
  }, []);

  const onPageChange = useCallback((page: number) => {
    setParams((prev) => ({ ...prev, page }));
  }, []);

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Pedidos</h1>
        <p className="text-muted-foreground">
          Gestiona los pedidos de la tienda: consulta el estado y marca los
          envíos y entregas.
        </p>
      </div>

      <div className="rounded-xl border border-border bg-background p-6 shadow-sm">
        <div className="pb-4">
          <Select
            onValueChange={(v) =>
              onFilterStatus(v === ALL_VALUE ? null : (v as OrderStatus))
            }
            defaultValue={ALL_VALUE}
          >
            <SelectTrigger className="w-full sm:w-52">
              <SelectValue placeholder="Estado" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_VALUE}>Todos los estados</SelectItem>
              {STATUS_OPTIONS.map((o) => (
                <SelectItem key={o.value} value={o.value}>
                  {o.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <OrderTable
          orders={ordersPage?.content ?? []}
          loading={isFetching}
          totalElements={ordersPage?.totalElements ?? 0}
          currentPage={params.page ?? 0}
          pageSize={params.size ?? 20}
          onPageChange={onPageChange}
        />
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/orders/')({
  component: OrdersPage,
});
