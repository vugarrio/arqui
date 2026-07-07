import type { ProductResponse } from '@arqui/shared';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Textarea } from '@/components/ui/textarea';

interface DiscontinueProductDialogProps {
  product: ProductResponse | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onConfirm: (reason?: string) => void;
  loading?: boolean;
}

export function DiscontinueProductDialog({
  product,
  open,
  onOpenChange,
  onConfirm,
  loading = false,
}: DiscontinueProductDialogProps) {
  const [reason, setReason] = useState('');

  function handleOpenChange(next: boolean) {
    if (!next) setReason('');
    onOpenChange(next);
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Descatalogar producto</DialogTitle>
          <DialogDescription>
            {product && (
              <>
                Esta acción es irreversible. <strong>{product.name}</strong> (
                {product.sku}) pasará a estado descatalogado y no se podrá
                volver a editar ni publicar.
              </>
            )}
          </DialogDescription>
        </DialogHeader>

        <Textarea
          placeholder="Motivo (opcional)"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          rows={3}
        />

        <DialogFooter className="gap-2">
          <DialogClose asChild>
            <Button variant="outline" disabled={loading}>
              Cancelar
            </Button>
          </DialogClose>
          <Button
            variant="destructive"
            onClick={() => onConfirm(reason.trim() || undefined)}
            disabled={loading}
          >
            {loading ? 'Descatalogando...' : 'Descatalogar'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
