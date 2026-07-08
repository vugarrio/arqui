import { useEffect, useState } from 'react';

// Cuenta atrás en segundos hasta `expiresAt` (ventana de pago de 15 min,
// I- de order-ms). null/undefined -> sin cuenta atrás activa (0).
export function useCountdown(expiresAt: string | null | undefined): number {
  const [secondsLeft, setSecondsLeft] = useState(() =>
    computeSecondsLeft(expiresAt)
  );

  useEffect(() => {
    setSecondsLeft(computeSecondsLeft(expiresAt));
    if (!expiresAt) return;

    const interval = setInterval(() => {
      setSecondsLeft(computeSecondsLeft(expiresAt));
    }, 1_000);

    return () => clearInterval(interval);
  }, [expiresAt]);

  return secondsLeft;
}

function computeSecondsLeft(expiresAt: string | null | undefined): number {
  if (!expiresAt) return 0;
  const diffMs = new Date(expiresAt).getTime() - Date.now();
  return Math.max(0, Math.floor(diffMs / 1000));
}

export function formatCountdown(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${m}:${s.toString().padStart(2, '0')}`;
}
