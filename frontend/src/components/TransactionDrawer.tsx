import React from 'react';
import { X, RefreshCw, Ban, ArrowRight, Clock, ShieldAlert, CheckCircle2, ShieldCheck } from 'lucide-react';
import type { PaymentTransaction } from '../types';
import { formatMoney, formatShortTime, providerColor, providerLabel } from '../services/api';
import { AttemptStatusBadge, PaymentStatusBadge } from './StatusBadge';

interface Props {
  tx: PaymentTransaction | null;
  onClose: () => void;
  onRecover: (id: string, provider?: string) => void;
  onCancel: (id: string) => void;
  busy?: boolean;
}

export function TransactionDrawer({ tx, onClose, onRecover, onCancel, busy }: Props) {
  if (!tx) return null;

  const canRecover = tx.status === 'FAILED' || tx.status === 'RECOVERING';
  const canCancel = tx.status === 'PENDING' || tx.status === 'RECOVERING';

  return (
    <div className="backdrop" onClick={onClose}>
      <aside className="drawer" onClick={(e) => e.stopPropagation()} role="dialog" aria-label="Transaction trace">
        <div className="drawer-header">
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 6 }}>
              <span className="mono" style={{ fontWeight: 700, fontSize: 13.5, color: 'var(--text-primary)' }}>
                {tx.orderReference}
              </span>
              <PaymentStatusBadge status={tx.status} />
              {tx.failoverUsed && <span className="badge badge-recovered">Failover</span>}
            </div>
            <div style={{ fontSize: 24, fontWeight: 800, fontFamily: 'var(--font-display)' }} className="tabular">
              {formatMoney(tx.amountCents, tx.currency)}
              <span style={{ fontSize: 13, fontWeight: 500, color: 'var(--text-muted)', marginLeft: 8 }}>
                {tx.currency} · {tx.paymentMethod}
              </span>
            </div>
          </div>
          <button className="btn btn-ghost btn-sm" onClick={onClose} aria-label="Close drawer">
            <X size={18} />
          </button>
        </div>

        <div className="drawer-body">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12, marginBottom: 18 }}>
            <MetaField label="Transaction ID" value={tx.id.slice(0, 18) + '…'} mono />
            <MetaField label="Routing Strategy" value={tx.routingStrategy} mono />
            <MetaField label="Idempotency Key" value={tx.idempotencyKey} mono />
            <MetaField label="Correlation ID" value={tx.correlationId || '—'} mono />
            <MetaField label="Final Provider" value={providerLabel(tx.selectedProviderCode)} />
            <MetaField label="Provider Ref" value={tx.providerReference || '—'} mono />
            <MetaField label="Customer" value={tx.customerEmailMasked} />
            <MetaField label="Total Latency" value={`${tx.processingTimeMs} ms (${tx.attemptCount} attempt${tx.attemptCount === 1 ? '' : 's'})`} />
          </div>

          {tx.failureMessage && (
            <div style={{
              background: 'var(--danger-soft)',
              border: '1px solid var(--danger-border)',
              borderRadius: 'var(--radius-sm)',
              padding: '12px 14px',
              marginBottom: 18,
              fontSize: 12.5,
              color: 'var(--danger)'
            }}>
              <div style={{ fontWeight: 700, display: 'flex', alignItems: 'center', gap: 6, marginBottom: 3 }}>
                <ShieldAlert size={14} /> {tx.failureCode || 'FAILURE'}
              </div>
              {tx.failureMessage}
            </div>
          )}

          <div className="divider" />

          <h4 style={{ fontSize: 13.5, fontWeight: 700, marginBottom: 14, display: 'flex', alignItems: 'center', gap: 7 }}>
            <ShieldCheck size={15} color="var(--brand)" />
            Orchestration & Failover Trace
          </h4>

          <div className="timeline">
            {tx.attempts.map((a) => {
              const nodeCls =
                a.status === 'SUCCEEDED' ? 'ok' :
                a.status === 'SKIPPED_CIRCUIT_OPEN' ? 'skip' :
                a.status === 'TIMEOUT' ? 'warn' : 'err';
              return (
                <div className="timeline-item" key={a.id}>
                  <span className={`timeline-node ${nodeCls}`} />
                  <div className="timeline-card">
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, marginBottom: 6 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <span className="mono" style={{ fontWeight: 700, fontSize: 11.5, color: 'var(--text-muted)' }}>
                          #{a.attemptNumber}
                        </span>
                        <span style={{ fontWeight: 700, fontSize: 13, color: providerColor(a.providerCode) }}>
                          {providerLabel(a.providerCode)}
                        </span>
                        <AttemptStatusBadge status={a.status} />
                      </div>
                      <span className="mono tabular" style={{ fontSize: 11.5, color: 'var(--text-muted)' }}>
                        {a.latencyMs}ms
                      </span>
                    </div>

                    <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 6 }}>
                      {a.routingReason || 'Evaluated by adaptive routing engine'}
                      {a.routingScore > 0 && (
                        <span className="mono" style={{ marginLeft: 8, color: 'var(--brand)', fontWeight: 600 }}>
                          score {a.routingScore.toFixed(3)}
                        </span>
                      )}
                    </div>

                    {a.backoffDelayMs > 0 && (
                      <div style={{ fontSize: 11.5, color: 'var(--warning)', display: 'flex', alignItems: 'center', gap: 5, marginBottom: 4 }}>
                        <Clock size={12} /> Exponential backoff jitter applied: <strong>{a.backoffDelayMs} ms</strong>
                      </div>
                    )}

                    {a.errorMessage && (
                      <div style={{ fontSize: 11.5, color: a.status === 'SKIPPED_CIRCUIT_OPEN' ? 'var(--text-muted)' : 'var(--danger)' }}>
                        <strong className="mono">{a.errorCode}</strong> — {a.errorMessage}
                        {a.status !== 'SKIPPED_CIRCUIT_OPEN' && (
                          <span style={{ marginLeft: 6, fontWeight: 600 }}>
                            ({a.retryable ? 'Retryable' : 'Non-retryable'})
                          </span>
                        )}
                      </div>
                    )}

                    {a.providerReference && (
                      <div style={{ fontSize: 11.5, color: 'var(--success)', display: 'flex', alignItems: 'center', gap: 5 }}>
                        <CheckCircle2 size={12} /> Authorized ref: <span className="mono">{a.providerReference}</span>
                      </div>
                    )}

                    <div style={{ fontSize: 11, color: 'var(--text-faint)', marginTop: 6 }}>
                      {formatShortTime(a.attemptedAt)}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        <div className="drawer-footer">
          {canCancel && (
            <button className="btn btn-secondary btn-sm" onClick={() => onCancel(tx.id)} disabled={busy}>
              <Ban size={14} /> Cancel
            </button>
          )}
          {canRecover && (
            <button className="btn btn-primary btn-sm" onClick={() => onRecover(tx.id)} disabled={busy}>
              <RefreshCw size={14} /> Recover via Best Provider <ArrowRight size={13} />
            </button>
          )}
          <button className="btn btn-secondary btn-sm" onClick={onClose}>Close</button>
        </div>
      </aside>
    </div>
  );
}

function MetaField({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div style={{ background: 'var(--bg-subtle)', border: '1px solid var(--border-subtle)', borderRadius: 8, padding: '8px 11px' }}>
      <div style={{ fontSize: 10.5, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.05em', color: 'var(--text-faint)' }}>
        {label}
      </div>
      <div className={mono ? 'mono' : ''} style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--text-primary)', marginTop: 2, wordBreak: 'break-all' }}>
        {value}
      </div>
    </div>
  );
}
