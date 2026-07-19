import type { AppNotification, NotificationPage, User } from '@arqui/shared';
import { notificationsApi, useAuthStore } from '@arqui/shared';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { NotificationBell } from './notification-bell';

const USER: User = {
  id: '33333333-3333-3333-3333-333333333333',
  email: 'ana@example.com',
  firstName: 'Ana',
  lastName: 'García',
  roles: ['ROLE_USER'],
} as User;

function notification(id: string, subject: string): AppNotification {
  return {
    id,
    userId: USER.id,
    channel: 'WEB',
    status: 'SENT',
    priority: 'NORMAL',
    subject,
    body: `cuerpo de ${subject}`,
    recipientContact: USER.id,
    createdAt: '2026-07-18T10:00:00Z',
    sentAt: '2026-07-18T10:00:01Z',
    readAt: null,
  };
}

function page(items: AppNotification[]): NotificationPage {
  return {
    content: items,
    page: 0,
    size: 20,
    totalElements: items.length,
    totalPages: 1,
  };
}

function renderBell() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <NotificationBell />
    </QueryClientProvider>
  );
}

describe('NotificationBell', () => {
  beforeEach(() => {
    useAuthStore.setState({ user: USER });
  });

  afterEach(() => {
    useAuthStore.setState({ user: null });
    vi.restoreAllMocks();
  });

  it('muestra el contador de no leídas en el badge', async () => {
    vi.spyOn(notificationsApi, 'listWebUnread').mockResolvedValue(
      page([notification('n1', 'Pedido enviado'), notification('n2', 'Pedido entregado')])
    );

    renderBell();

    expect(await screen.findByText('2')).toBeInTheDocument();
  });

  it('el badge muestra el total real aunque supere la página listada', async () => {
    vi.spyOn(notificationsApi, 'listWebUnread').mockResolvedValue({
      ...page([notification('n1', 'Pedido enviado')]),
      totalElements: 35,
      totalPages: 2,
    });

    renderBell();

    expect(await screen.findByText('35')).toBeInTheDocument();
  });

  it('abre el panel al pulsar la campanita y lista las notificaciones', async () => {
    vi.spyOn(notificationsApi, 'listWebUnread').mockResolvedValue(
      page([notification('n1', 'Pedido enviado')])
    );
    const user = userEvent.setup();

    renderBell();
    await screen.findByText('1');
    await user.click(screen.getByRole('button', { name: 'Notificaciones' }));

    expect(screen.getByText('Pedido enviado')).toBeInTheDocument();
    expect(screen.getByText('cuerpo de Pedido enviado')).toBeInTheDocument();
  });

  it('marca como leída al pulsar una notificación', async () => {
    vi.spyOn(notificationsApi, 'listWebUnread').mockResolvedValue(
      page([notification('n1', 'Pedido enviado')])
    );
    const markAsRead = vi
      .spyOn(notificationsApi, 'markAsRead')
      .mockResolvedValue({ ...notification('n1', 'Pedido enviado'), status: 'READ' });
    const user = userEvent.setup();

    renderBell();
    await screen.findByText('1');
    await user.click(screen.getByRole('button', { name: 'Notificaciones' }));
    await user.click(screen.getByText('Pedido enviado'));

    // react-query añade un segundo argumento (contexto) al mutationFn:
    // se asserta solo el primero, que es el id que viaja al micro.
    expect(markAsRead).toHaveBeenCalledTimes(1);
    expect(markAsRead.mock.calls[0][0]).toBe('n1');
  });

  it('sin pendientes no muestra badge y el panel avisa de que no hay nada', async () => {
    vi.spyOn(notificationsApi, 'listWebUnread').mockResolvedValue(page([]));
    const user = userEvent.setup();

    renderBell();
    await user.click(screen.getByRole('button', { name: 'Notificaciones' }));

    expect(
      await screen.findByText('No tienes notificaciones pendientes')
    ).toBeInTheDocument();
  });
});
