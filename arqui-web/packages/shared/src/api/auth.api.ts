import type {
  AuthResponse,
  LoginRequest,
  RegisterRequest,
  User,
} from '../types/auth.types';
import api from './axios';

export const authApi = {
  login(data: LoginRequest) {
    return api.post<AuthResponse>('/auth/login', data).then((r) => r.data);
  },

  register(data: RegisterRequest) {
    return api.post<AuthResponse>('/auth/register', data).then((r) => r.data);
  },

  getMe() {
    return api.get<User>('/users/me').then((r) => r.data);
  },

  refresh(refreshToken: string) {
    return api
      .post<AuthResponse>('/auth/refresh', { refreshToken })
      .then((r) => r.data);
  },
};
