// Punto de entrada único de @arqui/shared.
// Las apps (web, cms) importan SIEMPRE desde aquí, nunca de rutas internas.

export { adminOrdersApi } from './api/admin-orders.api';
export { authApi } from './api/auth.api';
export { api, setAuthHandlers } from './api/axios';
export { cartApi } from './api/cart.api';
export { couponsApi } from './api/coupons.api';
export { invoicesApi } from './api/invoices.api';
export { notificationsApi } from './api/notifications.api';
export { ordersApi } from './api/orders.api';
export { productsApi } from './api/products.api';
export { rolesApi } from './api/roles.api';
export { stockApi } from './api/stock.api';
export { usersApi } from './api/users.api';
export { handleServerError } from './lib/handle-server-error';
export type {
  LoginFormValues,
  RegisterFormValues,
} from './schemas/auth.schema';
export { loginSchema, registerSchema } from './schemas/auth.schema';
export type { ShippingAddressFormValues } from './schemas/checkout.schema';
export { shippingAddressSchema } from './schemas/checkout.schema';
export {
  authGetters,
  rolesFromToken,
  selectIsAdmin,
  selectIsAuthenticated,
  selectUserName,
  useAuthStore,
  useIsAdmin,
  useIsAuthenticated,
  useUserName,
} from './stores/authStore';
export type * from './types/auth.types';
export type * from './types/invoice.types';
export type * from './types/notification.types';
export type * from './types/order.types';
export type * from './types/product.types';
export {
  PRODUCT_BRANDS,
  PRODUCT_CATEGORIES,
  PRODUCT_TAX_RATES,
} from './types/product.types';
export type * from './types/user-management.types';
