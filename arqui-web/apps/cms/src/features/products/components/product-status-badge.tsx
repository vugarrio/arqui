import type { ProductStatus } from '@arqui/shared';
import { Badge } from '@/components/ui/badge';

const statusConfig: Record<
  ProductStatus,
  { label: string; className: string }
> = {
  DRAFT: {
    label: 'Borrador',
    className:
      'bg-amber-100 text-amber-800 border-amber-200 hover:bg-amber-100',
  },
  PUBLISHED: {
    label: 'Publicado',
    className:
      'bg-emerald-100 text-emerald-800 border-emerald-200 hover:bg-emerald-100',
  },
  DISCONTINUED: {
    label: 'Descatalogado',
    className: 'bg-red-100 text-red-800 border-red-200 hover:bg-red-100',
  },
};

interface ProductStatusBadgeProps {
  status: ProductStatus;
}

export function ProductStatusBadge({ status }: ProductStatusBadgeProps) {
  const config = statusConfig[status];
  return (
    <Badge variant="outline" className={config.className}>
      {config.label}
    </Badge>
  );
}
