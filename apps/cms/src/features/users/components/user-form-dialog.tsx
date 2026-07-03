import type {
  CreateUserRequest,
  ManagedUser,
  Role,
  UpdateUserRequest,
  UserStatus,
} from '@arqui/shared';
import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect } from 'react';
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
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import type {
  CreateUserFormValues,
  UpdateUserFormValues,
} from '@/features/users/schemas/user.schema';
import {
  createUserSchema,
  updateUserSchema,
} from '@/features/users/schemas/user.schema';

export interface UserFormPayload {
  userData: CreateUserRequest | UpdateUserRequest;
  roles: string[];
  status?: UserStatus;
}

interface UserFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  user?: ManagedUser | null;
  roles: Role[];
  onSave: (payload: UserFormPayload) => Promise<void>;
  loading?: boolean;
}

// Formulario creación
function CreateForm({
  roles,
  onSave,
  onCancel,
  loading,
}: {
  roles: Role[];
  onSave: (payload: UserFormPayload) => Promise<void>;
  onCancel: () => void;
  loading?: boolean;
}) {
  const form = useForm<CreateUserFormValues>({
    resolver: zodResolver(createUserSchema),
    defaultValues: {
      firstName: '',
      lastName: '',
      email: '',
      password: '',
      address: { street: '', city: '', zipCode: '', country: '' },
      roles: [],
    },
  });

  async function onSubmit(values: CreateUserFormValues) {
    const { roles: selectedRoles, address, ...rest } = values;
    const hasAddress = address && Object.values(address).some((v) => v);
    await onSave({
      userData: {
        ...rest,
        address: hasAddress ? address : undefined,
      } as CreateUserRequest,
      roles: selectedRoles,
    });
  }

  return (
    <Form {...form}>
      <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
        <div className="grid grid-cols-2 gap-4">
          <FormField
            control={form.control}
            name="firstName"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Nombre *</FormLabel>
                <FormControl>
                  <Input {...field} />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="lastName"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Apellidos *</FormLabel>
                <FormControl>
                  <Input {...field} />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
        </div>
        <FormField
          control={form.control}
          name="email"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Email *</FormLabel>
              <FormControl>
                <Input type="email" {...field} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={form.control}
          name="password"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Contraseña *</FormLabel>
              <FormControl>
                <Input type="password" {...field} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />

        {/* Direccion */}
        <fieldset className="rounded-md border border-border p-4 space-y-3">
          <legend className="text-sm font-semibold px-1">Direccion</legend>
          <FormField
            control={form.control}
            name="address.street"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Calle</FormLabel>
                <FormControl>
                  <Input placeholder="Calle y numero" {...field} />
                </FormControl>
              </FormItem>
            )}
          />
          <div className="grid grid-cols-2 gap-4">
            <FormField
              control={form.control}
              name="address.city"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Ciudad</FormLabel>
                  <FormControl>
                    <Input {...field} />
                  </FormControl>
                </FormItem>
              )}
            />
            <FormField
              control={form.control}
              name="address.zipCode"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Codigo postal</FormLabel>
                  <FormControl>
                    <Input {...field} />
                  </FormControl>
                </FormItem>
              )}
            />
          </div>
          <FormField
            control={form.control}
            name="address.country"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Pais</FormLabel>
                <FormControl>
                  <Input {...field} />
                </FormControl>
              </FormItem>
            )}
          />
        </fieldset>

        {/* Roles con checkboxes */}
        <FormField
          control={form.control}
          name="roles"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Roles *</FormLabel>
              <div className="flex flex-wrap gap-3 pt-1">
                {roles.map((role) => (
                  <label
                    key={role.id}
                    className="flex items-center gap-2 cursor-pointer text-sm"
                  >
                    <input
                      type="checkbox"
                      value={role.name}
                      checked={field.value.includes(role.name)}
                      onChange={(e) => {
                        const current = field.value;
                        if (e.target.checked) {
                          field.onChange([...current, role.name]);
                        } else {
                          field.onChange(
                            current.filter((r) => r !== role.name)
                          );
                        }
                      }}
                      className="rounded"
                    />
                    {role.name.replace(/^ROLE_/, '')}
                  </label>
                ))}
              </div>
              <FormMessage />
            </FormItem>
          )}
        />

        <DialogFooter>
          <Button
            type="button"
            variant="outline"
            onClick={onCancel}
            disabled={loading}
          >
            Cancelar
          </Button>
          <Button type="submit" disabled={loading}>
            {loading ? 'Guardando...' : 'Guardar'}
          </Button>
        </DialogFooter>
      </form>
    </Form>
  );
}

// Formulario edicion
function EditForm({
  user,
  roles,
  onSave,
  onCancel,
  loading,
}: {
  user: ManagedUser;
  roles: Role[];
  onSave: (payload: UserFormPayload) => Promise<void>;
  onCancel: () => void;
  loading?: boolean;
}) {
  const form = useForm<UpdateUserFormValues>({
    resolver: zodResolver(updateUserSchema),
    defaultValues: {
      firstName: user.firstName,
      lastName: user.lastName,
      address: {
        street: user.address?.street ?? '',
        city: user.address?.city ?? '',
        zipCode: user.address?.zipCode ?? '',
        country: user.address?.country ?? '',
      },
      roles: [...user.roles],
      status: user.status,
    },
  });

  // Reset al cambiar usuario
  useEffect(() => {
    form.reset({
      firstName: user.firstName,
      lastName: user.lastName,
      address: {
        street: user.address?.street ?? '',
        city: user.address?.city ?? '',
        zipCode: user.address?.zipCode ?? '',
        country: user.address?.country ?? '',
      },
      roles: [...user.roles],
      status: user.status,
    });
  }, [user, form]);

  async function onSubmit(values: UpdateUserFormValues) {
    const { roles: selectedRoles, status, address, ...rest } = values;
    const hasAddress = address && Object.values(address).some((v) => v);
    await onSave({
      userData: {
        ...rest,
        address: hasAddress ? address : undefined,
      } as UpdateUserRequest,
      roles: selectedRoles,
      status,
    });
  }

  return (
    <Form {...form}>
      <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
        <div className="grid grid-cols-2 gap-4">
          <FormField
            control={form.control}
            name="firstName"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Nombre *</FormLabel>
                <FormControl>
                  <Input {...field} />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="lastName"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Apellidos *</FormLabel>
                <FormControl>
                  <Input {...field} />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
        </div>

        {/* Email deshabilitado en edicion */}
        <FormItem>
          <FormLabel>Email</FormLabel>
          <Input value={user.email} disabled />
        </FormItem>

        {/* Direccion */}
        <fieldset className="rounded-md border border-border p-4 space-y-3">
          <legend className="text-sm font-semibold px-1">Direccion</legend>
          <FormField
            control={form.control}
            name="address.street"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Calle</FormLabel>
                <FormControl>
                  <Input placeholder="Calle y numero" {...field} />
                </FormControl>
              </FormItem>
            )}
          />
          <div className="grid grid-cols-2 gap-4">
            <FormField
              control={form.control}
              name="address.city"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Ciudad</FormLabel>
                  <FormControl>
                    <Input {...field} />
                  </FormControl>
                </FormItem>
              )}
            />
            <FormField
              control={form.control}
              name="address.zipCode"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Codigo postal</FormLabel>
                  <FormControl>
                    <Input {...field} />
                  </FormControl>
                </FormItem>
              )}
            />
          </div>
          <FormField
            control={form.control}
            name="address.country"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Pais</FormLabel>
                <FormControl>
                  <Input {...field} />
                </FormControl>
              </FormItem>
            )}
          />
        </fieldset>

        {/* Roles */}
        <FormField
          control={form.control}
          name="roles"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Roles *</FormLabel>
              <div className="flex flex-wrap gap-3 pt-1">
                {roles.map((role) => (
                  <label
                    key={role.id}
                    className="flex items-center gap-2 cursor-pointer text-sm"
                  >
                    <input
                      type="checkbox"
                      value={role.name}
                      checked={field.value.includes(role.name)}
                      onChange={(e) => {
                        const current = field.value;
                        if (e.target.checked) {
                          field.onChange([...current, role.name]);
                        } else {
                          field.onChange(
                            current.filter((r) => r !== role.name)
                          );
                        }
                      }}
                      className="rounded"
                    />
                    {role.name.replace(/^ROLE_/, '')}
                  </label>
                ))}
              </div>
              <FormMessage />
            </FormItem>
          )}
        />

        {/* Estado (solo edicion) */}
        <FormField
          control={form.control}
          name="status"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Estado</FormLabel>
              <Select onValueChange={field.onChange} value={field.value}>
                <FormControl>
                  <SelectTrigger>
                    <SelectValue placeholder="Seleccionar estado" />
                  </SelectTrigger>
                </FormControl>
                <SelectContent>
                  <SelectItem value="ACTIVE">Activo</SelectItem>
                  <SelectItem value="INACTIVE">Inactivo</SelectItem>
                  <SelectItem value="SUSPENDED">Suspendido</SelectItem>
                </SelectContent>
              </Select>
            </FormItem>
          )}
        />

        <DialogFooter>
          <Button
            type="button"
            variant="outline"
            onClick={onCancel}
            disabled={loading}
          >
            Cancelar
          </Button>
          <Button type="submit" disabled={loading}>
            {loading ? 'Guardando...' : 'Guardar'}
          </Button>
        </DialogFooter>
      </form>
    </Form>
  );
}

export function UserFormDialog({
  open,
  onOpenChange,
  user,
  roles,
  onSave,
  loading = false,
}: UserFormDialogProps) {
  const isEditMode = !!user;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>
            {isEditMode ? 'Editar usuario' : 'Nuevo usuario'}
          </DialogTitle>
        </DialogHeader>

        {isEditMode && user ? (
          <EditForm
            user={user}
            roles={roles}
            onSave={onSave}
            onCancel={() => onOpenChange(false)}
            loading={loading}
          />
        ) : (
          <CreateForm
            roles={roles}
            onSave={onSave}
            onCancel={() => onOpenChange(false)}
            loading={loading}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}
