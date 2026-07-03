import {
  selectIsAdmin,
  selectIsAuthenticated,
  selectUserName,
  useAuthStore,
} from '@arqui/shared';

function formatSeconds(s: number): string {
  const m = Math.floor(s / 60);
  const sec = s % 60;
  return `${String(m).padStart(2, '0')}:${String(sec).padStart(2, '0')}`;
}

function truncate(str: string | null, len = 40): string {
  if (!str) return 'null';
  return str.length > len ? `${str.slice(0, len)}…` : str;
}

function val(v: unknown): string {
  if (v === null || v === undefined) return 'null';
  if (Array.isArray(v)) return v.length ? v.join(', ') : '[]';
  return String(v);
}

export function AuthDebugPanel() {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const isAdmin = useAuthStore(selectIsAdmin);
  const userName = useAuthStore(selectUserName);
  const token = useAuthStore((s) => s.token);
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const user = useAuthStore((s) => s.user);
  const loading = useAuthStore((s) => s.loading);
  const error = useAuthStore((s) => s.error);
  const sessionSecondsLeft = useAuthStore((s) => s.sessionSecondsLeft);
  const sessionWarning = useAuthStore((s) => s.sessionWarning);

  return (
    <div className="w-full max-w-lg rounded-xl border border-border bg-sidebar p-4 font-mono text-xs text-sidebar-foreground shadow-sm">
      {/* Cabecera */}
      <div className="mb-3 flex items-center gap-2">
        <span className="inline-block h-2 w-2 rounded-full bg-emerald-400" />
        <span className="font-semibold text-sm">Auth Store Debug</span>
      </div>

      {/* Sección: tokens */}
      <Section title="Tokens">
        <Row label="token" value={truncate(token)} muted />
        <Row label="refreshToken" value={truncate(refreshToken)} muted />
      </Section>

      {/* Sección: estado de sesión */}
      <Section title="Sesión">
        <Row
          label="isAuthenticated"
          value={val(isAuthenticated)}
          colored={isAuthenticated}
        />
        <Row label="isAdmin" value={val(isAdmin)} colored={isAdmin} />
        <Row label="userName" value={userName || '—'} />
        <Row
          label="sessionSecondsLeft"
          value={
            sessionSecondsLeft > 0 ? formatSeconds(sessionSecondsLeft) : '—'
          }
          warn={sessionWarning}
        />
        <Row
          label="sessionWarning"
          value={val(sessionWarning)}
          warn={sessionWarning}
        />
      </Section>

      {/* Sección: estado de la petición */}
      <Section title="Estado">
        <Row label="loading" value={val(loading)} />
        <Row label="error" value={error ?? 'null'} />
      </Section>

      {/* Sección: objeto user */}
      <Section title="user">
        {user ? (
          <>
            <Row label="id" value={val(user.id)} />
            <Row label="firstName" value={val(user.firstName)} />
            <Row label="lastName" value={val(user.lastName)} />
            <Row label="email" value={val(user.email)} />
            <Row label="roles" value={val(user.roles)} />
          </>
        ) : (
          <p className="text-sidebar-foreground/40 pl-2">null</p>
        )}
      </Section>
    </div>
  );
}

function Section({
  title,
  children,
}: {
  title: string;
  children: React.ReactNode;
}) {
  return (
    <div className="mb-3">
      <p className="mb-1 text-[10px] font-semibold uppercase tracking-widest text-sidebar-foreground/40">
        {title}
      </p>
      <table className="w-full border-separate border-spacing-y-0.5">
        <tbody>{children}</tbody>
      </table>
    </div>
  );
}

function Row({
  label,
  value,
  colored,
  muted,
  warn,
}: {
  label: string;
  value: string;
  colored?: boolean;
  muted?: boolean;
  warn?: boolean;
}) {
  return (
    <tr>
      <td className="w-40 pr-4 text-rose-400 align-top shrink-0">{label}</td>
      <td
        className={
          warn
            ? 'text-amber-400'
            : colored
              ? 'text-emerald-400'
              : muted
                ? 'text-sidebar-foreground/50 break-all'
                : 'text-sidebar-foreground/90'
        }
      >
        {value}
      </td>
    </tr>
  );
}
