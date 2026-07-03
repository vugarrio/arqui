import type {
  AssignRolesRequest,
  ChangeUserStatusRequest,
  CreateUserRequest,
  GetUsersParams,
  ManagedUser,
  PageResponse,
  UpdateUserRequest,
} from '../types/user-management.types';
import api from './axios';

export const usersApi = {
  getUsers(params?: GetUsersParams) {
    return api
      .get<PageResponse<ManagedUser>>('/users', { params })
      .then((r) => r.data);
  },

  getUserById(id: string) {
    return api.get<ManagedUser>(`/users/${id}`).then((r) => r.data);
  },

  createUser(data: CreateUserRequest) {
    return api.post<ManagedUser>('/users', data).then((r) => r.data);
  },

  updateUser(id: string, data: UpdateUserRequest) {
    return api.put<ManagedUser>(`/users/${id}`, data).then((r) => r.data);
  },

  assignRoles(id: string, data: AssignRolesRequest) {
    return api.put<ManagedUser>(`/users/${id}/roles`, data).then((r) => r.data);
  },

  changeStatus(id: string, data: ChangeUserStatusRequest) {
    return api
      .patch<ManagedUser>(`/users/${id}/status`, data)
      .then((r) => r.data);
  },

  deleteUser(id: string) {
    return api.delete(`/users/${id}`);
  },
};
