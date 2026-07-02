import api from './axios'
import type { Role } from '@/types/user-management.types'

export const rolesApi = {
  getRoles() {
    return api.get<Role[]>('/roles').then((r) => r.data)
  },
}
