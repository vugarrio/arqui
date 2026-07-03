import type { Role, UserStatus } from '@arqui/shared';
import { Plus, Search } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';

interface UserTableToolbarProps {
  roles: Role[];
  onSearch: (query: string) => void;
  onCreate: () => void;
  onFilterRole: (role: string | null) => void;
  onFilterStatus: (status: UserStatus | null) => void;
}

const DEBOUNCE_MS = 400;

export function UserTableToolbar({
  roles,
  onSearch,
  onCreate,
  onFilterRole,
  onFilterStatus,
}: UserTableToolbarProps) {
  const [searchValue, setSearchValue] = useState('');
  const debounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    if (debounceRef.current) clearTimeout(debounceRef.current);
    debounceRef.current = setTimeout(() => {
      onSearch(searchValue);
    }, DEBOUNCE_MS);
    return () => {
      if (debounceRef.current) clearTimeout(debounceRef.current);
    };
  }, [searchValue, onSearch]);

  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between mb-4">
      <div className="flex flex-1 flex-col gap-2 sm:flex-row sm:items-center">
        <div className="relative flex-1 max-w-sm">
          <Search className="absolute left-2.5 top-2.5 h-4 w-4 text-muted-foreground" />
          <Input
            placeholder="Buscar usuarios..."
            value={searchValue}
            onChange={(e) => setSearchValue(e.target.value)}
            className="pl-8"
          />
        </div>

        <Select
          onValueChange={(val) => onFilterRole(val === 'all' ? null : val)}
          defaultValue="all"
        >
          <SelectTrigger className="w-full sm:w-40">
            <SelectValue placeholder="Todos los roles" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">Todos los roles</SelectItem>
            {roles.map((role) => (
              <SelectItem key={role.id} value={role.name}>
                {role.name.replace(/^ROLE_/, '')}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>

        <Select
          onValueChange={(val) =>
            onFilterStatus(val === 'all' ? null : (val as UserStatus))
          }
          defaultValue="all"
        >
          <SelectTrigger className="w-full sm:w-40">
            <SelectValue placeholder="Todos los estados" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">Todos los estados</SelectItem>
            <SelectItem value="ACTIVE">Activo</SelectItem>
            <SelectItem value="INACTIVE">Inactivo</SelectItem>
            <SelectItem value="SUSPENDED">Suspendido</SelectItem>
          </SelectContent>
        </Select>
      </div>

      <Button onClick={onCreate} className="shrink-0">
        <Plus className="mr-2 h-4 w-4" />
        Nuevo usuario
      </Button>
    </div>
  );
}
