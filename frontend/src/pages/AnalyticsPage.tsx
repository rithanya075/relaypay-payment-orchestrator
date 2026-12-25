import React, { useEffect, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ComposedChart,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis
} from 'recharts';
import type { AuditLog, ErrorBreakdown, OverviewMetrics, TrendPoint } from '../types';
import { api, formatShortTime, providerColor, providerLabel } from '../services/api';

interface Props {
  overview: OverviewMetrics | null;
  trends: TrendPoint[];
  auditLogs: AuditLog[];
}

export function AnalyticsPage({ overview, trends, auditLogs }: Props) {
  const [errors, setErrors] = useState<ErrorBreakdown[]>([]);

  useEffect(() => {
    api.getErrors().then(setErrors).catch(() => {});
  }, [overview?.totalTransactions]);

  const providerPerf = (overview?.providerDistribution ?? []).map((p) => ({
    name: providerLabel(p.providerCode),
    code: p.providerCode,
    latency: Math.round(p.ewmaLatencyMs),
    successRate: p.successRatePct
  }));

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>Analytics & Observability</h1>
          <p>Latency percentiles, success-rate trends, error taxonomy (retryable vs issuer declines), and immutable INR audit history.</p>
        </div>
      </div>

      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-label">P50 Latency</div>
          <div className="kpi-value tabular">{Math.round(overview?.p50LatencyMs ?? 0)} ms</div>
          <div className="kpi-foot">Median orchestration time</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">P95 Latency</div>
          <div className="kpi-value tabular">{Math.round(overview?.p95LatencyMs ?? 0)} ms</div>
          <div className="kpi-foot">Includes failover hops</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">P99 Latency</div>
          <div className="kpi-value tabular">{Math.round(overview?.p99LatencyMs ?? 0)} ms</div>
          <div className="kpi-foot">Tail latency ceiling</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">Open Circuit Breakers</div>
          <div className="kpi-value tabular" style={{ color: (overview?.openCircuits ?? 0) > 0 ? 'var(--danger)' : 'var(--success)' }}>
            {overview?.openCircuits ?? 0}
          </div>
          <div className="kpi-foot">{overview?.healthyProviders ?? 0} / {overview?.totalProviders ?? 3} providers healthy</div>
        </div>
      </div>

      <div className="grid-2">
        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Success Rate & Latency Trend</div>
              <div className="card-subtitle">Dual-axis authorization health over time</div>
            </div>
          </div>
          <div className="card-pad" style={{ height: 270 }}>
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={trends}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e8edf4" vertical={false} />
                <XAxis dataKey="label" tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                <YAxis yAxisId="left" tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                <YAxis yAxisId="right" orientation="right" tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                <Tooltip contentStyle={{ borderRadius: 10, fontSize: 12 }} />
                <Bar yAxisId="left" dataKey="succeeded" name="Succeeded" fill="#1d4ed8" radius={[4, 4, 0, 0]} />
                <Bar yAxisId="left" dataKey="failed" name="Failed" fill="#ef4444" radius={[4, 4, 0, 0]} />
                <Line yAxisId="right" type="monotone" dataKey="avgLatencyMs" name="Avg Latency (ms)" stroke="#0f766e" strokeWidth={2.2} dot={false} />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Provider EWMA Latency Comparison</div>
              <div className="card-subtitle">Live smoothed response times across adapters</div>
            </div>
          </div>
          <div className="card-pad" style={{ height: 270 }}>
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={providerPerf} layout="vertical" margin={{ left: 10 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e8edf4" horizontal={false} />
                <XAxis type="number" tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                <YAxis type="category" dataKey="name" tick={{ fill: '#0f172a', fontSize: 12, fontWeight: 600 }} axisLine={false} tickLine={false} width={80} />
                <Tooltip formatter={(val: number) => [`${val} ms`, 'EWMA Latency']} contentStyle={{ borderRadius: 10, fontSize: 12 }} />
                <Bar dataKey="latency" radius={[0, 6, 6, 0]} barSize={28}>
                  {providerPerf.map((entry, idx) => (
                    <Cell key={idx} fill={providerColor(entry.code)} />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      <div className="grid-2-1">
        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Error Taxonomy Breakdown</div>
              <div className="card-subtitle">Separates transient failures (failover/retry) from terminal declines</div>
            </div>
          </div>
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Error Code</th>
                  <th>Classification</th>
                  <th className="text-right">Occurrences</th>
                  <th className="text-right">Avg Latency</th>
                </tr>
              </thead>
              <tbody>
                {errors.length === 0 ? (
                  <tr>
                    <td colSpan={4} style={{ textAlign: 'center', padding: 28, color: 'var(--text-muted)' }}>No errors recorded yet.</td>
                  </tr>
                ) : (
                  errors.map((e) => (
                    <tr key={e.errorCode}>
                      <td className="mono" style={{ fontWeight: 700 }}>{e.errorCode}</td>
                      <td>
                        <span className={`badge ${e.retryable ? 'badge-warning' : 'badge-danger'}`}>
                          {e.retryable ? 'Retryable / Failover' : 'Terminal Decline'}
                        </span>
                      </td>
                      <td className="text-right mono tabular" style={{ fontWeight: 700 }}>{e.count}</td>
                      <td className="text-right mono tabular" style={{ color: 'var(--text-muted)' }}>{Math.round(e.avgLatencyMs)} ms</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div className="card-title">Recent Audit Events</div>
          </div>
          <div className="card-pad" style={{ maxHeight: 340, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
            {auditLogs.map((log) => (
              <div key={log.id} style={{ borderBottom: '1px solid var(--border-subtle)', paddingBottom: 9 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11 }}>
                  <span className="mono" style={{ fontWeight: 700, color: 'var(--brand)' }}>{log.action}</span>
                  <span style={{ color: 'var(--text-faint)' }}>{formatShortTime(log.createdAt)}</span>
                </div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>{log.details}</div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
