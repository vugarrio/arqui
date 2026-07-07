import type { ProductStatus } from '@arqui/shared';
import { PRODUCT_CATEGORIES } from '@arqui/shared';
import { Plus, Search } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';

const ALL_VALUE = '__all__';

interface ProductTableToolbarProps {
  onSearch: (query: string) => void;
  onCreate: () => void;
  onFilterStatus: (status: ProductStatus | null) => void;
  onFilterCategory: (categoryId: string | null) => void;
}

export function ProductTableToolbar({
  onSearch,
  onCreate,
  onFilterStatus,
  onFilterCategory,
}: ProductTableToolbarProps) {
  const [query, setQuery] = useState('');

  function handleSearchSubmit(e: React.FormEvent) {
    e.preventDefault();
    onSearch(query);
  }

  return (
    <div className="flex flex-col gap-3 pb-4 sm:flex-row sm:items-center sm:justify-between">
      <div className="flex flex-1 flex-col gap-2 sm:flex-row sm:items-center">
        <form
          onSubmit={handleSearchSubmit}
          className="relative w-full sm:max-w-xs"
        >
          <Search className="absolute left-2.5 top-2.5 h-4 w-4 text-muted-foreground" />
          <Input
            placeholder="Buscar por nombre o descripción..."
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            className="pl-8"
          />
        </form>

        <Select
          onValueChange={(v) =>
            onFilterStatus(v === ALL_VALUE ? null : (v as ProductStatus))
          }
          defaultValue={ALL_VALUE}
        >
          <SelectTrigger className="w-full sm:w-40">
            <SelectValue placeholder="Estado" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL_VALUE}>Todos los estados</SelectItem>
            <SelectItem value="DRAFT">Borrador</SelectItem>
            <SelectItem value="PUBLISHED">Publicado</SelectItem>
            <SelectItem value="DISCONTINUED">Descatalogado</SelectItem>
          </SelectContent>
        </Select>

        <Select
          onValueChange={(v) => onFilterCategory(v === ALL_VALUE ? null : v)}
          defaultValue={ALL_VALUE}
        >
          <SelectTrigger className="w-full sm:w-44">
            <SelectValue placeholder="Categoría" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL_VALUE}>Todas las categorías</SelectItem>
            {PRODUCT_CATEGORIES.map((c) => (
              <SelectItem key={c.id} value={c.id}>
                {c.label}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      <Button onClick={onCreate} className="shrink-0">
        <Plus className="mr-1.5 h-4 w-4" />
        Nuevo producto
      </Button>
    </div>
  );
}
