import type { CouponResponse } from '@arqui/shared';
import { Ban } from 'lucide-react';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/components/ui/alert-dialog';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', { style: 'currency', currency }).format(
    amount
  );
}

function formatDate(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(new Date(iso));
}

function discountLabel(coupon: CouponResponse): string {
  return coupon.type === 'PERCENT'
    ? `${coupon.value} %`
    : formatMoney(coupon.value, 'EUR');
}

function usageLabel(coupon: CouponResponse): string {
  if (coupon.maxRedemptions == null) {
    return `${coupon.activeRedemptions} / ∞`;
  }
  return `${coupon.activeRedemptions} / ${coupon.maxRedemptions}`;
}

interface CouponTableProps {
  coupons: CouponResponse[];
  loading: boolean;
  onDeactivate: (code: string) => void;
  deactivating?: boolean;
}

export function CouponTable({
  coupons,
  loading,
  onDeactivate,
  deactivating = false,
}: CouponTableProps) {
  if (!loading && coupons.length === 0) {
    return (
      <p className="py-8 text-center text-sm text-muted-foreground">
        Aún no hay cupones. Crea el primero para lanzar una promoción.
      </p>
    );
  }

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Código</TableHead>
          <TableHead>Descuento</TableHead>
          <TableHead>Compra mínima</TableHead>
          <TableHead>Ventana de validez</TableHead>
          <TableHead>Usos</TableHead>
          <TableHead>Estado</TableHead>
          <TableHead className="text-right">Acciones</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {coupons.map((coupon) => (
          <TableRow key={coupon.id}>
            <TableCell className="font-medium">{coupon.code}</TableCell>
            <TableCell>{discountLabel(coupon)}</TableCell>
            <TableCell>
              {coupon.minOrderAmount
                ? formatMoney(
                    coupon.minOrderAmount.amount,
                    coupon.minOrderAmount.currency
                  )
                : '—'}
            </TableCell>
            <TableCell className="text-xs text-muted-foreground">
              {formatDate(coupon.validFrom)} → {formatDate(coupon.validUntil)}
            </TableCell>
            <TableCell>{usageLabel(coupon)}</TableCell>
            <TableCell>
              {coupon.active ? (
                <Badge>Activo</Badge>
              ) : (
                <Badge variant="secondary">Inactivo</Badge>
              )}
            </TableCell>
            <TableCell className="text-right">
              {coupon.active && (
                <AlertDialog>
                  <AlertDialogTrigger asChild>
                    <Button size="sm" variant="outline" disabled={deactivating}>
                      <Ban className="mr-1 h-3.5 w-3.5" />
                      Desactivar
                    </Button>
                  </AlertDialogTrigger>
                  <AlertDialogContent>
                    <AlertDialogHeader>
                      <AlertDialogTitle>
                        ¿Desactivar {coupon.code}?
                      </AlertDialogTitle>
                      <AlertDialogDescription>
                        Deja de canjearse inmediatamente y no se puede reactivar
                        (crea otro si te equivocaste). Los pedidos que ya lo
                        usaron no se tocan.
                      </AlertDialogDescription>
                    </AlertDialogHeader>
                    <AlertDialogFooter>
                      <AlertDialogCancel>Cancelar</AlertDialogCancel>
                      <AlertDialogAction
                        onClick={() => onDeactivate(coupon.code)}
                      >
                        Desactivar
                      </AlertDialogAction>
                    </AlertDialogFooter>
                  </AlertDialogContent>
                </AlertDialog>
              )}
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
