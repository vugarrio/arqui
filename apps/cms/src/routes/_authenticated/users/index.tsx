import type {
  CreateUserRequest,
  GetUsersParams,
  ManagedUser,
  SortDirection,
  UpdateUserRequest,
  UserStatus,
} from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { useCallback, useState } from 'react';
import { toast } from 'sonner';
import { UserDeleteDialog } from '@/features/users/components/user-delete-dialog';
import type { UserFormPayload } from '@/features/users/components/user-form-dialog';
import { UserFormDialog } from '@/features/users/components/user-form-dialog';
import { UserTable } from '@/features/users/components/user-table';
import { UserTableToolbar } from '@/features/users/components/user-table-toolbar';
import {
  useAssignRoles,
  useChangeUserStatus,
  useCreateUser,
  useDeleteUser,
  useRolesQuery,
  useUpdateUser,
  useUsersQuery,
} from '@/features/users/hooks/useUsers';

function UsersPage() {
  const [params, setParams] = useState<GetUsersParams>({
    page: 0,
    size: 10,
    sort: 'firstName',
    direction: 'ASC',
  });
  const [formOpen, setFormOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [editingUser, setEditingUser] = useState<ManagedUser | null>(null);
  const [deletingUser, setDeletingUser] = useState<ManagedUser | null>(null);

  const { data: usersPage, isFetching } = useUsersQuery(params);
  const { data: roles = [] } = useRolesQuery();

  const createUser = useCreateUser();
  const updateUser = useUpdateUser();
  const assignRoles = useAssignRoles();
  const changeStatus = useChangeUserStatus();
  const deleteUser = useDeleteUser();

  function rolesChanged(original: string[], next: string[]): boolean {
    return (
      original.length !== next.length ||
      [...original].sort().join() !== [...next].sort().join()
    );
  }

  function onCreateClick() {
    setEditingUser(null);
    setFormOpen(true);
  }

  function onEditClick(user: ManagedUser) {
    setEditingUser(user);
    setFormOpen(true);
  }

  function onDeleteClick(user: ManagedUser) {
    setDeletingUser(user);
    setDeleteOpen(true);
  }

  async function onSaveUser(payload: UserFormPayload) {
    try {
      if (editingUser) {
        const userId = editingUser.id;
        const originalStatus = editingUser.status;
        const originalRoles = editingUser.roles;

        await updateUser.mutateAsync({
          id: userId,
          data: payload.userData as UpdateUserRequest,
        });

        if (rolesChanged(originalRoles, payload.roles)) {
          await assignRoles.mutateAsync({
            id: userId,
            data: { roles: payload.roles },
          });
        }

        if (payload.status !== undefined && payload.status !== originalStatus) {
          await changeStatus.mutateAsync({
            id: userId,
            data: { status: payload.status },
          });
        }

        toast.success('Usuario actualizado correctamente');
      } else {
        const created = await createUser.mutateAsync(
          payload.userData as CreateUserRequest
        );
        await assignRoles.mutateAsync({
          id: created.id,
          data: { roles: payload.roles },
        });
        toast.success('Usuario creado correctamente');
      }
      setFormOpen(false);
      setEditingUser(null);
    } catch {
      toast.error('No se pudo guardar el usuario. Intentalo de nuevo.');
      throw new Error('Save failed');
    }
  }

  async function onConfirmDelete() {
    if (!deletingUser) return;
    try {
      await deleteUser.mutateAsync(deletingUser.id);
      toast.success('Usuario eliminado correctamente');
      setDeleteOpen(false);
      setDeletingUser(null);
    } catch {
      toast.error('No se pudo eliminar el usuario. Intentalo de nuevo.');
    }
  }

  const onSearch = useCallback((query: string) => {
    setParams((prev) => ({ ...prev, search: query || undefined, page: 0 }));
  }, []);

  const onPageChange = useCallback((page: number) => {
    setParams((prev) => ({ ...prev, page }));
  }, []);

  const onSortChange = useCallback(
    (field: string, direction: SortDirection) => {
      setParams((prev) => ({ ...prev, sort: field, direction, page: 0 }));
    },
    []
  );

  const onFilterRole = useCallback((role: string | null) => {
    setParams((prev) => ({ ...prev, role: role ?? undefined, page: 0 }));
  }, []);

  const onFilterStatus = useCallback((status: UserStatus | null) => {
    setParams((prev) => ({ ...prev, status: status ?? undefined, page: 0 }));
  }, []);

  const isFormSaving =
    createUser.isPending ||
    updateUser.isPending ||
    assignRoles.isPending ||
    changeStatus.isPending;

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">
          Gestion de usuarios
        </h1>
        <p className="text-muted-foreground">
          Administra los usuarios y sus permisos en el sistema.
        </p>
      </div>

      <div className="rounded-xl border border-border bg-background p-6 shadow-sm">
        <UserTableToolbar
          roles={roles}
          onSearch={onSearch}
          onCreate={onCreateClick}
          onFilterRole={onFilterRole}
          onFilterStatus={onFilterStatus}
        />

        <UserTable
          users={usersPage?.content ?? []}
          loading={isFetching}
          totalElements={usersPage?.totalElements ?? 0}
          currentPage={params.page ?? 0}
          pageSize={params.size ?? 10}
          sortField={params.sort ?? 'firstName'}
          sortDirection={params.direction ?? 'ASC'}
          onEdit={onEditClick}
          onDelete={onDeleteClick}
          onPageChange={onPageChange}
          onSortChange={onSortChange}
        />
      </div>

      <UserFormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        user={editingUser}
        roles={roles}
        onSave={onSaveUser}
        loading={isFormSaving}
      />

      <UserDeleteDialog
        open={deleteOpen}
        onOpenChange={setDeleteOpen}
        user={deletingUser}
        onConfirm={onConfirmDelete}
        loading={deleteUser.isPending}
      />
    </div>
  );
}

export const Route = createFileRoute('/_authenticated/users/')({
  component: UsersPage,
});
