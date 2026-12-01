import { AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useAuthStore } from '../stores/authStore';
import api, { setAuthHandlers } from './axios';

function jwt(secondsFromNow: number): string {
  const payload = btoa(
    JSON.stringify({
      exp: Math.floor(Date.now() / 1000) + secondsFromNow,
      roles: ['ROLE_ADMIN'],
    })
  );
  return `header.${payload}.signature`;
}

function unauthorized(config: AxiosRequestConfig) {
  return Promise.reject(
    new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config as never, null, {
      status: 401,
      statusText: 'Unauthorized',
      data: {},
      headers: {},
      config,
    } as AxiosResponse)
  );
}

function ok(config: AxiosRequestConfig, data: unknown): Promise<AxiosResponse> {
  return Promise.resolve({
    status: 200,
    statusText: 'OK',
    data,
    headers: {},
    config,
  } as AxiosResponse);
}

/** URLs pedidas al backend, en orden, para poder contar los /auth/refresh. */
let requested: string[] = [];
const onSessionExpired = vi.fn();

beforeEach(() => {
  requested = [];
  onSessionExpired.mockClear();
  localStorage.clear();
  sessionStorage.clear();
  useAuthStore.setState({
    user: null,
    token: jwt(-10),
    refreshToken: 'refresh-token',
  });
  localStorage.setItem('token', jwt(-10));
  localStorage.setItem('refreshToken', 'refresh-token');
  setAuthHandlers({
    tryRefresh: () => useAuthStore.getState().tryRefresh(),
    onSessionExpired,
  });
});

describe('interceptor de 401', () => {
  it('con el refresh token caducado intenta refrescar UNA vez y cierra sesión', async () => {
    api.defaults.adapter = (config) => {
      requested.push(config.url ?? '');
      return unauthorized(config);
    };

    await expect(api.get('/users/me')).rejects.toThrow();

    // El fallo del propio /auth/refresh no debe realimentar el ciclo de refresh
    expect(requested.filter((url) => url === '/auth/refresh')).toHaveLength(1);
    expect(useAuthStore.getState().token).toBeNull();
    expect(localStorage.getItem('token')).toBeNull();
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
  });

  it('refresca una sola vez aunque varias peticiones fallen a la vez', async () => {
    api.defaults.adapter = (config) => {
      requested.push(config.url ?? '');
      return unauthorized(config);
    };

    await Promise.allSettled([
      api.get('/users/me'),
      api.get('/orders'),
      api.get('/products'),
    ]);

    expect(requested.filter((url) => url === '/auth/refresh')).toHaveLength(1);
  });

  it('si el refresh funciona reintenta la petición original con el token nuevo', async () => {
    const tokenNuevo = jwt(3600);
    api.defaults.adapter = (config) => {
      requested.push(config.url ?? '');
      if (config.url === '/auth/refresh') {
        return ok(config, { token: tokenNuevo, refreshToken: 'refresh-2' });
      }
      // El primer /users/me va con el token caducado; el reintento, con el nuevo
      const auth = config.headers?.Authorization;
      if (auth === `Bearer ${tokenNuevo}`) return ok(config, { id: 'u-1' });
      return unauthorized(config);
    };

    const response = await api.get('/users/me');

    expect(response.data).toEqual({ id: 'u-1' });
    expect(requested).toEqual(['/users/me', '/auth/refresh', '/users/me']);
    expect(useAuthStore.getState().token).toBe(tokenNuevo);
    expect(onSessionExpired).not.toHaveBeenCalled();
  });

  it('sin refresh token cierra la sesión sin llamar al backend', async () => {
    useAuthStore.setState({ refreshToken: null });
    api.defaults.adapter = (config) => {
      requested.push(config.url ?? '');
      return unauthorized(config);
    };

    await expect(api.get('/users/me')).rejects.toThrow();

    expect(requested).toEqual(['/users/me']);
    expect(useAuthStore.getState().token).toBeNull();
  });
});
