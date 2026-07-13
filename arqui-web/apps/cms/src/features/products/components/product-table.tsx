import type { ProductResponse, StockLevel } from '@arqui/shared';
import { Link } from '@tanstack/react-router';
import { PackagePlus } from 'lucide-react';
import { Button } from '@/components/ui/button';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { ProductStatusBadge } from './product-status-badge';

interface ProductTableProps {
  products: ProductResponse[];
  loading: boolean;
  totalElements: number;
  currentPage: number;
  pageSize: number;
  onPageChange: (page: number) => void;
  stockLevels: Map<string, StockLevel>;
  onReceiveStock: (product: ProductResponse) => void;
}

function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('es-ES', {
    style: 'currency',
    currency,
  }).format(amount);
}

// Físico con ficha → "disponible / totales" (disponible en rojo si 0). Digital
// o sin ficha (borrador aún no replicado) → "—".
function StockCell({
  product,
  level,
}: {
  product: ProductResponse;
  level?: StockLevel;
}) {
  if (product.type === 'DIGITAL' || !level) {
    return <span className="text-muted-foreground">—</span>;
  }
  return (
    <span className="text-sm">
      <span className={level.available === 0 ? 'font-medium text-red-600' : ''}>
        {level.available}
      </span>
      <span className="text-muted-foreground"> / {level.onHand}</span>
    </span>
  );
}

export function ProductTable({
  products,
  loading,
  totalElements,
  currentPage,
  pageSize,
  onPageChange,
  stockLevels,
  onReceiveStock,
}: ProductTableProps) {
  const totalPages = Math.ceil(totalElements / pageSize);

  return (
    <div className="space-y-4">
      <div className="rounded-md border border-border">
        <Table>
          <TableHeader>
            <TableRow className="bg-muted/50 hover:bg-muted/50">
              <TableHead>SKU</TableHead>
              <TableHead>Nombre</TableHead>
              <TableHead>Tipo</TableHead>
              <TableHead>Precio</TableHead>
              <TableHead>Stock</TableHead>
              <TableHead>Estado</TableHead>
              <TableHead className="text-right">Acciones</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {loading ? (
              <TableRow>
                <TableCell
                  colSpan={7}
                  className="text-center py-10 text-muted-foreground"
                >
                  Cargando...
                </TableCell>
              </TableRow>
            ) : products.length === 0 ? (
              <TableRow>
                <TableCell
                  colSpan={7}
                  className="text-center py-10 text-muted-foreground"
                >
                  No se encontraron productos
                </TableCell>
              </TableRow>
            ) : (
              products.map((product) => (
                <TableRow key={product.id} className="hover:bg-muted/30">
                  <TableCell className="font-mono text-sm">
                    {product.sku}
                  </TableCell>
                  <TableCell className="font-medium">{product.name}</TableCell>
                  <TableCell className="text-sm text-muted-foreground">
                    {product.type === 'DIGITAL' ? 'Digital' : 'Físico'}
                  </TableCell>
                  <TableCell className="text-sm">
                    {formatMoney(
                      product.currentPrice.amount,
                      product.currentPrice.currency
                    )}
                  </TableCell>
                  <TableCell>
                    <StockCell
                      product={product}
                      level={stockLevels.get(product.id)}
                    />
                  </TableCell>
                  <TableCell>
                    <ProductStatusBadge status={product.status} />
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex justify-end gap-2">
                      {product.type === 'PHYSICAL' && (
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => onReceiveStock(product)}
                        >
                          <PackagePlus className="mr-1 h-3.5 w-3.5" />
                          Recibir
                        </Button>
                      )}
                      <Button variant="outline" size="sm" asChild>
                        <Link
                          to="/products/$productId"
                          params={{ productId: product.id }}
                        >
                          Ver ficha
                        </Link>
                      </Button>
                    </div>
                  </TableCell>
                </TableRow>
              ))
            )}
          </TableBody>
        </Table>
      </div>

      {totalPages > 1 && (
        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span>
            Mostrando {currentPage * pageSize + 1}–
            {Math.min((currentPage + 1) * pageSize, totalElements)} de{' '}
            {totalElements} productos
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
