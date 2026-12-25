import React from 'react';
import type { AttemptStatus, CircuitState, HealthStatus, PaymentStatus, RecoveryStatus } from '../types';

export function PaymentStatusBadge({ status }: { status: PaymentStatus }) {
  const map: Record<PaymentStatus, { cls: string; dot: string; label: string }> = {
    SUCCEEDED: { cls: 'badge-success', dot: 'green', label: 'Succeeded' },
    RECOVERED: { cls: 'badge-recovered', dot: 'teal', label: 'Recovered' },
    RECOVERING: { cls: 'badge-warning', dot: 'amber', label: 'Recovering' },
    PROCESSING: { cls: 'badge-brand', dot: 'blue', label: 'Processing' },
    PENDING: { cls: 'badge-neutral', dot: 'blue', label: 'Pending' },
    FAILED: { cls: 'badge-danger', dot: 'red', label: 'Failed' },
    CANCELLED: { cls: 'badge-neutral', dot: 'red', label: 'Cancelled' }
  };
  const cfg = map[status] ?? { cls: 'badge-neutral', dot: 'blue', label: status };
  return (
    <span className={`badge ${cfg.cls}`}>
      <span className={`status-dot ${cfg.dot}`} />
      {cfg.label}
    </span>
  );
}

export function CircuitBadge({ state }: { state: CircuitState }) {
  const map: Record<CircuitState, { cls: string; dot: string; label: string }> = {
    CLOSED: { cls: 'badge-success', dot: 'green', label: 'CLOSED' },
    HALF_OPEN: { cls: 'badge-warning', dot: 'amber', label: 'HALF-OPEN' },
    OPEN: { cls: 'badge-danger', dot: 'red', label: 'OPEN' }
  };
  const cfg = map[state];
  return (
    <span className={`badge ${cfg.cls} mono`} style={{ fontSize: 10.5 }}>
      <span className={`status-dot ${cfg.dot}`} />
      {cfg.label}
    </span>
  );
}

export function HealthBadge({ status }: { status: HealthStatus }) {
  const map: Record<HealthStatus, { cls: string; label: string }> = {
    HEALTHY: { cls: 'badge-success', label: 'Healthy' },
    DEGRADED: { cls: 'badge-warning', label: 'Degraded' },
    DOWN: { cls: 'badge-danger', label: 'Down' }
  };
  const cfg = map[status];
  return <span className={`badge ${cfg.cls}`}>{cfg.label}</span>;
}

export function AttemptStatusBadge({ status }: { status: AttemptStatus }) {
  const map: Record<AttemptStatus, { cls: string; label: string }> = {
    SUCCEEDED: { cls: 'badge-success', label: 'Succeeded' },
    FAILED: { cls: 'badge-danger', label: 'Failed' },
    TIMEOUT: { cls: 'badge-warning', label: 'Timeout' },
    SKIPPED_CIRCUIT_OPEN: { cls: 'badge-neutral', label: 'Circuit Open' }
  };
  const cfg = map[status];
  return <span className={`badge ${cfg.cls}`}>{cfg.label}</span>;
}

export function RecoveryStatusBadge({ status }: { status: RecoveryStatus }) {
  const map: Record<RecoveryStatus, { cls: string; label: string }> = {
    PENDING: { cls: 'badge-warning', label: 'Scheduled' },
    PROCESSING: { cls: 'badge-brand', label: 'Retrying' },
    SUCCEEDED: { cls: 'badge-recovered', label: 'Recovered' },
    DEAD_LETTER: { cls: 'badge-danger', label: 'Dead Letter' }
  };
  const cfg = map[status];
  return <span className={`badge ${cfg.cls}`}>{cfg.label}</span>;
}
