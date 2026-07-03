import type { UserStatus } from '@arqui/shared';
import { Badge } from '@/components/ui/badge';

const statusConfig: Record<UserStatus, { label: string; className: string }> = {
  ACTIVE: {
    label: 'Activo',
    className:
      'bg-emerald-100 text-emerald-800 border-emerald-200 hover:bg-emerald-100',
  },
  INACTIVE: { label: 'Inactivo', className: '' },
  SUSPENDED: {
    label: 'Suspendido',
    className: 'bg-red-100 text-red-800 border-red-200 hover:bg-red-100',
  },
};

interface UserStatusBadgeProps {
  status: UserStatus;
}

export function UserStatusBadge({ status }: UserStatusBadgeProps) {
  const config = statusConfig[status];
  return (
    <Badge variant="outline" className={config.className}>
      {config.label}
    </Badge>
  );
}
