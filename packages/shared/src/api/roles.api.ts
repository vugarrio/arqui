import type { Role } from '../types/user-management.types';
import api from './axios';

export const rolesApi = {
  getRoles() {
    return api.get<Role[]>('/roles').then((r) => r.data);
  },
};
