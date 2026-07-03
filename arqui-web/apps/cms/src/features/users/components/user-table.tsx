import type { ManagedUser, SortDirection } from '@arqui/shared';
import { ArrowDown, ArrowUp, ArrowUpDown, Pencil, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { cn } from '@/lib/utils';
import { UserAvatarCell } from './user-avatar-cell';
import { UserRoleBadge } from './user-role-badge';
import { UserStatusBadge } from './user-status-badge';

interface UserTableProps {
  users: ManagedUser[];
  loading: boolean;
  totalElements: number;
  currentPage: number;
  pageSize: number;
  sortField: string;
  sortDirection: SortDirection;
  onEdit: (user: ManagedUser) => void;
  onDelete: (user: ManagedUser) => void;
  onPageChange: (page: number) => void;
  onSortChange: (field: string, direction: SortDirection) => void;
}

function SortIcon({
  field,
  sortField,
  sortDirection,
}: {
  field: string;
  sortField: string;
  sortDirection: SortDirection;
}) {
  if (sortField !== field)
    return <ArrowUpDown className="ml-1 h-3.5 w-3.5 opacity-40" />;
  return sortDirection === 'ASC' ? (
    <ArrowUp className="ml-1 h-3.5 w-3.5 text-primary" />
  ) : (
    <ArrowDown className="ml-1 h-3.5 w-3.5 text-primary" />
  );
}

export function UserTable({
  users,
  loading,
  totalElements,
  currentPage,
  pageSize,
  sortField,
  sortDirection,
  onEdit,
  onDelete,
  onPageChange,
  onSortChange,
}: UserTableProps) {
  const totalPages = Math.ceil(totalElements / pageSize);

  function handleSort(field: string) {
    if (sortField === field) {
      onSortChange(field, sortDirection === 'ASC' ? 'DESC' : 'ASC');
    } else {
      onSortChange(field, 'ASC');
    }
  }

  return (
    <div className="space-y-4">
      <div className="rounded-md border border-border">
        <Table>
          <TableHeader>
            <TableRow className="bg-muted/50 hover:bg-muted/50">
              <TableHead
                className={cn(
                  'cursor-pointer select-none',
                  sortField === 'firstName' && 'text-primary'
                )}
                onClick={() => handleSort('firstName')}
              >
                <span className="inline-flex items-center">
                  Usuario
                  <SortIcon
                    field="firstName"
                    sortField={sortField}
                    sortDirection={sortDirection}
                  />
                </span>
              </TableHead>
              <TableHead
                className={cn(
                  'cursor-pointer select-none',
                  sortField === 'email' && 'text-primary'
                )}
                onClick={() => handleSort('email')}
              >
                <span className="inline-flex items-center">
                  Email
                  <SortIcon
                    field="email"
                    sortField={sortField}
                    sortDirection={sortDirection}
                  />
                </span>
              </TableHead>
              <TableHead>Roles</TableHead>
              <TableHead>Estado</TableHead>
              <TableHead className="text-right">Acciones</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {loading ? (
              <TableRow>
                <TableCell
                  colSpan={5}
                  className="text-center py-10 text-muted-foreground"
                >
                  Cargando...
                </TableCell>
              </TableRow>
            ) : users.length === 0 ? (
              <TableRow>
                <TableCell
                  colSpan={5}
                  className="text-center py-10 text-muted-foreground"
                >
                  No se encontraron usuarios
                </TableCell>
              </TableRow>
            ) : (
              users.map((user) => (
                <TableRow key={user.id} className="hover:bg-muted/30">
                  <TableCell className="py-3">
                    <UserAvatarCell user={user} />
                  </TableCell>
                  <TableCell className="text-sm text-muted-foreground">
                    {user.email}
                  </TableCell>
                  <TableCell>
                    <UserRoleBadge roles={user.roles} />
                  </TableCell>
                  <TableCell>
                    <UserStatusBadge status={user.status} />
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex items-center justify-end gap-1">
                      <Button
                        variant="ghost"
                        size="icon"
                        onClick={() => onEdit(user)}
                        title="Editar usuario"
                        className="h-8 w-8 text-muted-foreground hover:text-foreground"
                      >
                        <Pencil className="h-4 w-4" />
                      </Button>
                      <Button
                        variant="ghost"
                        size="icon"
                        onClick={() => onDelete(user)}
                        title="Eliminar usuario"
                        className="h-8 w-8 text-muted-foreground hover:text-destructive"
                      >
                        <Trash2 className="h-4 w-4" />
                      </Button>
                    </div>
                  </TableCell>
                </TableRow>
              ))
            )}
          </TableBody>
        </Table>
      </div>

      {/* Paginación */}
      {totalPages > 1 && (
        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span>
            Mostrando {currentPage * pageSize + 1}–
            {Math.min((currentPage + 1) * pageSize, totalElements)} de{' '}
            {totalElements} usuarios
          </span>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={currentPage === 0}
              onClick={() => onPageChange(currentPage - 1)}
            >
              Anterior
            </Button>
            <span className="px-2 font-medium text-foreground">
              Página {currentPage + 1} de {totalPages}
            </span>
            <Button
              variant="outline"
              size="sm"
              disabled={currentPage >= totalPages - 1}
              onClick={() => onPageChange(currentPage + 1)}
            >
              Siguiente
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}
