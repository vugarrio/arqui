import type { CreateCouponRequest } from '@arqui/shared';
import { couponsApi } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

const COUPONS_KEY = ['coupons'];

export function useCouponsQuery() {
  return useQuery({
    queryKey: COUPONS_KEY,
    queryFn: () => couponsApi.getCoupons(),
  });
}

export function useCreateCoupon() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: CreateCouponRequest) => couponsApi.createCoupon(data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: COUPONS_KEY });
    },
  });
}

export function useDeactivateCoupon() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (code: string) => couponsApi.deactivateCoupon(code),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: COUPONS_KEY });
    },
  });
}
