import type { ReceiveStockRequest, StockLevel } from '@arqui/shared';
import { stockApi } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

const STOCK_KEY = 'stock';

// Consulta batch de existencias. Devuelve un Map<productId, StockLevel> para que
// la tabla resuelva cada fila en O(1). La query solo corre si hay ids físicos.
export function useStockLevelsQuery(productIds: string[]) {
  const sortedIds = [...productIds].sort();
  return useQuery({
    queryKey: [STOCK_KEY, sortedIds],
    queryFn: async () => {
      const levels = await stockApi.getLevels(sortedIds);
      return new Map<string, StockLevel>(levels.map((l) => [l.productId, l]));
    },
    enabled: sortedIds.length > 0,
    placeholderData: (prev) => prev,
  });
}

export function useReceiveStock() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      productId,
      data,
    }: {
      productId: string;
      data: ReceiveStockRequest;
    }) => stockApi.receiveStock(productId, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [STOCK_KEY] });
    },
  });
}
