import React from 'react';
import {
  Activity,
  ArrowUpRight,
  CheckCircle2,
  Clock,
  Flame,
  IndianRupee,
  ShieldCheck,
  Zap
} from 'lucide-react';
import {
  Area,
  AreaChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis
} from 'recharts';
import type { AuditLog, OverviewMetrics, PaymentProvider, PaymentTransaction, TrendPoint } from '../types';
import { formatMoney, formatRelative, providerColor, providerLabel } from '../services/api';
import { CircuitBadge, HealthBadge, PaymentStatusBadge } from '../components/StatusBadge';

interface Props {
  overview: OverviewMetrics | null;
  trends: TrendPoint[];
  providers: PaymentProvider[];
  recentTx: PaymentTransaction[];
  auditLogs: AuditLog[];
  onSelectTx: (tx: PaymentTransaction) => void;
  onNavigate: (page: string) => void;
  onFireBurst: () => void;
  bursting: boolean;
}

export function OverviewPage({
  overview,
  trends,
  providers,
  recentTx,
  auditLogs,
  onSelectTx,
  onNavigate,
  onFireBurst,
  bursting
}: Props) {
  const pieData = (overview?.providerDistribution ?? []).map((d) => ({
    name: providerLabel(d.providerCode),
    value: Math.max(d.transactionCount, 0),
    pct: d.percentage,
    color: providerColor(d.providerCode)
  }));

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>Orchestration Overview</h1>
          <p>Real-time INR payment routing health, adaptive failover savings, and transaction telemetry (en-IN).</p>
        </div>
        <div className="toolbar">
          <button className="btn btn-secondary" onClick={onFireBurst} disabled={bursting}>
            <Zap size={15} /> {bursting ? 'Running Burst…' : 'Fire 10-Tx Burst'}
          </button>
          <button className="btn btn-primary" onClick={() => onNavigate('providers')}>
            <Flame size={15} /> Chaos & Circuits
          </button>
        </div>
      </div>

      {/* Executive KPI Row */}
      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-top">
            <span className="kpi-label">Processed Volume (24h)</span>
            <span className="kpi-icon"><IndianRupee size={15} /></span>
          </div>
          <div className="kpi-value tabular">{formatMoney(overview?.totalVolumeCents ?? 0)}</div>
          <div className="kpi-foot">
            <span className="kpi-delta positive tabular">{overview?.totalTransactions ?? 0} txns</span>
            <span>across {overview?.totalProviders ?? 3} providers</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-top">
            <span className="kpi-label">Authorization Success</span>
            <span className="kpi-icon"><CheckCircle2 size={15} /></span>
          </div>
          <div className="kpi-value tabular">{(overview?.successRatePct ?? 0).toFixed(1)}%</div>
          <div className="kpi-foot">
            <span className="kpi-delta positive tabular">{overview?.succeededCount ?? 0} settled</span>
            <span>· {overview?.failedCount ?? 0} failed</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-top">
            <span className="kpi-label">Failover Revenue Saved</span>
            <span className="kpi-icon"><ShieldCheck size={15} /></span>
          </div>
          <div className="kpi-value tabular" style={{ color: 'var(--recovered)' }}>
            {formatMoney(overview?.recoveredVolumeCents ?? 0)}
          </div>
          <div className="kpi-foot">
            <span className="kpi-delta positive tabular">{overview?.failoverSaves ?? 0} saves</span>
            <span>rescued automatically</span>
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-top">
            <span className="kpi-label">End-to-End Latency (P95)</span>
            <span className="kpi-icon"><Clock size={15} /></span>
          </div>
          <div className="kpi-value tabular">{Math.round(overview?.p95LatencyMs ?? 0)} ms</div>
          <div className="kpi-foot">
            <span className="tabular">P50 {Math.round(overview?.p50LatencyMs ?? 0)}ms</span>
            <span>· Avg {Math.round(overview?.avgLatencyMs ?? 0)}ms</span>
          </div>
        </div>
      </div>

      {/* Main Analytics Row */}
      <div className="grid-2-1">
        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Payment Volume & Failover Rescues</div>
              <div className="card-subtitle">Bucketed transaction outcomes over the active 24h window</div>
            </div>
            <span className="badge badge-brand">Live Telemetry</span>
          </div>
          <div className="card-pad" style={{ height: 280 }}>
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={trends} margin={{ top: 8, right: 12, left: -12, bottom: 0 }}>
                <defs>
                  <linearGradient id="gSuccess" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#1d4ed8" stopOpacity={0.18} />
                    <stop offset="95%" stopColor="#1d4ed8" stopOpacity={0.01} />
                  </linearGradient>
                  <linearGradient id="gFailover" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#0f766e" stopOpacity={0.22} />
                    <stop offset="95%" stopColor="#0f766e" stopOpacity={0.01} />
                  </linearGradient>
                </defs>
                <CartesianGrid strokeDasharray="3 3" stroke="#e8edf4" vertical={false} />
                <XAxis dataKey="label" tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                <YAxis tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                <Tooltip
                  contentStyle={{
                    borderRadius: 10,
                    border: '1px solid #e2e8f0',
                    boxShadow: '0 8px 24px rgba(15,23,42,.08)',
                    fontSize: 12
                  }}
                />
                <Area type="monotone" dataKey="succeeded" name="Succeeded" stroke="#1d4ed8" strokeWidth={2.2} fill="url(#gSuccess)" />
                <Area type="monotone" dataKey="failovers" name="Failover Saves" stroke="#0f766e" strokeWidth={2} fill="url(#gFailover)" />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Adaptive Traffic Split</div>
              <div className="card-subtitle">Share of routed transactions per provider</div>
            </div>
          </div>
          <div className="card-pad" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ height: 158 }}>
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie
                    data={pieData}
                    dataKey="value"
                    nameKey="name"
                    cx="50%"
                    cy="50%"
                    innerRadius={48}
                    outerRadius={72}
                    paddingAngle={3}
                  >
                    {pieData.map((entry, idx) => (
                      <Cell key={idx} fill={entry.color} />
                    ))}
                  </Pie>
                  <Tooltip formatter={(val: number) => [`${val} txns`, 'Volume']} />
                </PieChart>
              </ResponsiveContainer>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
              {(overview?.providerDistribution ?? []).map((p) => (
                <div key={p.providerCode} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 12.5 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <span className="status-dot" style={{ background: providerColor(p.providerCode) }} />
                    <span style={{ fontWeight: 600 }}>{providerLabel(p.providerCode)}</span>
                    <span style={{ color: 'var(--text-faint)', fontSize: 11.5 }}>{Math.round(p.ewmaLatencyMs)}ms</span>
                  </div>
                  <div className="mono tabular" style={{ fontWeight: 600 }}>
                    {p.percentage.toFixed(1)}% <span style={{ color: 'var(--text-faint)', fontWeight: 400 }}>({p.transactionCount})</span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* Provider Health Strip */}
      <div className="grid-3">
        {providers.map((p) => (
          <div className="card card-pad" key={p.code} style={{ cursor: 'pointer' }} onClick={() => onNavigate('providers')}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 12 }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
                  <span className="status-dot" style={{ background: providerColor(p.code) }} />
                  <span style={{ fontWeight: 700, fontSize: 14.5 }}>{p.displayName}</span>
                </div>
                <div style={{ fontSize: 11.5, color: 'var(--text-muted)', marginTop: 2 }}>
                  {p.region} · {p.adapterType}
                </div>
              </div>
              <CircuitBadge state={p.circuitState} />
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8, marginBottom: 10 }}>
              <div>
                <div style={{ fontSize: 10.5, color: 'var(--text-faint)', textTransform: 'uppercase', fontWeight: 600 }}>Success</div>
                <div className="mono tabular" style={{ fontWeight: 700, fontSize: 14 }}>{(p.rollingSuccessRate * 100).toFixed(1)}%</div>
              </div>
              <div>
                <div style={{ fontSize: 10.5, color: 'var(--text-faint)', textTransform: 'uppercase', fontWeight: 600 }}>EWMA Lat</div>
                <div className="mono tabular" style={{ fontWeight: 700, fontSize: 14 }}>{Math.round(p.ewmaLatencyMs)}ms</div>
              </div>
              <div>
                <div style={{ fontSize: 10.5, color: 'var(--text-faint)', textTransform: 'uppercase', fontWeight: 600 }}>Status</div>
                <div style={{ marginTop: 2 }}><HealthBadge status={p.healthStatus} /></div>
              </div>
            </div>

            <div className="bar-track">
              <div
                className="bar-fill"
                style={{
                  width: `${Math.max(4, p.rollingSuccessRate * 100)}%`,
                  background: p.circuitState === 'OPEN' ? 'var(--danger-dot)' : providerColor(p.code)
                }}
              />
            </div>
          </div>
        ))}
      </div>

      {/* Recent Transactions + Audit Feed */}
      <div className="grid-2-1">
        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Recent Orchestrated Payments</div>
              <div className="card-subtitle">Click any row to inspect the full failover & routing trace</div>
            </div>
            <button className="btn btn-ghost btn-sm" onClick={() => onNavigate('transactions')}>
              View all <ArrowUpRight size={14} />
            </button>
          </div>
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Order</th>
                  <th>Status</th>
                  <th>Provider</th>
                  <th className="text-right">Amount</th>
                  <th className="text-right">Latency</th>
                  <th>When</th>
                </tr>
              </thead>
              <tbody>
                {recentTx.slice(0, 7).map((tx) => (
                  <tr key={tx.id} className="clickable" onClick={() => onSelectTx(tx)}>
                    <td>
                      <div className="mono" style={{ fontWeight: 600 }}>{tx.orderReference}</div>
                      <div style={{ fontSize: 11.5, color: 'var(--text-muted)' }}>{tx.paymentMethod}</div>
                    </td>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                        <PaymentStatusBadge status={tx.status} />
                        {tx.failoverUsed && <span className="badge badge-recovered" style={{ fontSize: 10 }}>↻</span>}
                      </div>
                    </td>
                    <td>
                      <span style={{ fontWeight: 600, color: providerColor(tx.selectedProviderCode) }}>
                        {providerLabel(tx.selectedProviderCode)}
                      </span>
                    </td>
                    <td className="text-right mono tabular" style={{ fontWeight: 600 }}>
                      {formatMoney(tx.amountCents, tx.currency)}
                    </td>
                    <td className="text-right mono tabular" style={{ color: 'var(--text-muted)' }}>
                      {tx.processingTimeMs}ms
                    </td>
                    <td style={{ color: 'var(--text-muted)', fontSize: 12 }}>
                      {formatRelative(tx.createdAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">System Audit Stream</div>
              <div className="card-subtitle">Circuit trips, failovers & policy events</div>
            </div>
            <Activity size={15} color="var(--text-faint)" />
          </div>
          <div className="card-pad" style={{ display: 'flex', flexDirection: 'column', gap: 12, maxHeight: 390, overflowY: 'auto' }}>
            {auditLogs.slice(0, 8).map((log) => (
              <div key={log.id} style={{ borderBottom: '1px solid var(--border-subtle)', paddingBottom: 10 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 3 }}>
                  <span className="mono" style={{ fontSize: 11, fontWeight: 700, color: log.action.includes('OPEN') ? 'var(--danger)' : log.action.includes('RECOVER') || log.action.includes('FAILOVER') ? 'var(--recovered)' : 'var(--brand)' }}>
                    {log.action}
                  </span>
                  <span style={{ fontSize: 11, color: 'var(--text-faint)' }}>{formatRelative(log.createdAt)}</span>
                </div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)', lineHeight: 1.4 }}>{log.details}</div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
