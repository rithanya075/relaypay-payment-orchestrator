import React, { useEffect, useState } from 'react';
import { Activity, Flame, RefreshCw, ShieldAlert, Zap } from 'lucide-react';
import { Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import type { PaymentProvider, ProviderChaosConfig, ProviderHealthMetric } from '../types';
import { api, formatMoney, providerColor } from '../services/api';
import { CircuitBadge, HealthBadge } from '../components/StatusBadge';

interface Props {
  providers: PaymentProvider[];
  onRefresh: () => void;
  onNotify: (msg: string, type?: 'success' | 'error') => void;
  onFireBurst: () => void;
}

export function ProvidersPage({ providers, onRefresh, onNotify, onFireBurst }: Props) {
  const [metricsMap, setMetricsMap] = useState<Record<string, ProviderHealthMetric[]>>({});
  const [busyCode, setBusyCode] = useState<string | null>(null);

  const loadAllMetrics = async () => {
    const entries = await Promise.all(
      providers.map(async (p) => {
        try {
          const m = await api.getProviderMetrics(p.code, 12);
          return [p.code, m] as const;
        } catch {
          return [p.code, []] as const;
        }
      })
    );
    setMetricsMap(Object.fromEntries(entries));
  };

  useEffect(() => {
    if (providers.length > 0) loadAllMetrics();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [providers.length]);

  const handleCircuit = async (code: string, action: 'OPEN' | 'HALF_OPEN' | 'CLOSE' | 'RESET') => {
    setBusyCode(code);
    try {
      await api.controlCircuit(code, action);
      onNotify(`${code} circuit set to ${action}`, 'success');
      await onRefresh();
    } catch (e) {
      onNotify(e instanceof Error ? e.message : 'Action failed', 'error');
    } finally {
      setBusyCode(null);
    }
  };

  const handleProbe = async (code: string) => {
    setBusyCode(code);
    try {
      const res = await api.triggerHealthCheck(code);
      onNotify(`Probe ${code}: ${res.status} (${res.latencyMs}ms)`, 'success');
      await onRefresh();
      await loadAllMetrics();
    } catch (e) {
      onNotify(e instanceof Error ? e.message : 'Health probe failed', 'error');
    } finally {
      setBusyCode(null);
    }
  };

  const handleChaos = async (code: string, next: ProviderChaosConfig) => {
    setBusyCode(code);
    try {
      await api.updateChaos(code, next);
      onNotify(`Updated chaos config for ${code}`, 'success');
      await onRefresh();
      await loadAllMetrics();
    } catch (e) {
      onNotify(e instanceof Error ? e.message : 'Chaos update failed', 'error');
    } finally {
      setBusyCode(null);
    }
  };

  const handleToggleEnabled = async (p: PaymentProvider) => {
    setBusyCode(p.code);
    try {
      await api.updateProvider(p.code, { enabled: !p.enabled });
      onNotify(`${p.displayName} ${!p.enabled ? 'enabled' : 'disabled'}`, 'success');
      await onRefresh();
    } finally {
      setBusyCode(null);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>Providers & Chaos Engineering</h1>
          <p>Monitor all 3 independent simulated adapters, manually control circuit breakers, and inject live faults to test failover.</p>
        </div>
        <div className="toolbar">
          <button className="btn btn-secondary" onClick={onFireBurst}>
            <Zap size={15} /> Test Failover Burst
          </button>
          <button className="btn btn-secondary" onClick={() => { onRefresh(); loadAllMetrics(); }}>
            <RefreshCw size={15} /> Refresh All
          </button>
        </div>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
        {providers.map((p) => {
          const metrics = (metricsMap[p.code] ?? []).map((m, i) => ({
            idx: i + 1,
            avg: Math.round(m.avgLatencyMs),
            p95: Math.round(m.p95LatencyMs)
          }));
          const isBusy = busyCode === p.code;
          const color = providerColor(p.code);

          return (
            <div className="card" key={p.code}>
              <div className="card-header">
                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <div style={{
                    width: 38, height: 38, borderRadius: 10,
                    background: `${color}12`, border: `1px solid ${color}33`,
                    display: 'flex', alignItems: 'center', justifyContent: 'center',
                    color, fontWeight: 800, fontSize: 13
                  }}>
                    {p.code.slice(0, 2)}
                  </div>
                  <div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <span style={{ fontWeight: 700, fontSize: 16 }}>{p.displayName}</span>
                      <CircuitBadge state={p.circuitState} />
                      <HealthBadge status={p.healthStatus} />
                      {!p.enabled && <span className="badge badge-neutral">Disabled</span>}
                    </div>
                    <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 2 }}>
                      <span className="mono">{p.adapterType}</span> · {p.region} · Fee {(p.feePercentage * 100).toFixed(2)}% + {formatMoney(p.fixedFeeCents)} · Currencies: {p.supportedCurrencies}
                    </div>
                  </div>
                </div>

                <div className="toolbar">
                  <label className="switch">
                    <input type="checkbox" checked={p.enabled} onChange={() => handleToggleEnabled(p)} disabled={isBusy} />
                    <span className="switch-track" />
                    Enabled
                  </label>
                  <button className="btn btn-secondary btn-sm" onClick={() => handleProbe(p.code)} disabled={isBusy}>
                    <Activity size={13} /> Run Probe
                  </button>
                </div>
              </div>

              <div className="card-pad" style={{ display: 'grid', gridTemplateColumns: '1.1fr 1fr 1.15fr', gap: 22 }}>
                {/* Live Telemetry + Sparkline */}
                <div>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, marginBottom: 14 }}>
                    <StatBox label="Success Rate" value={`${(p.rollingSuccessRate * 100).toFixed(1)}%`} />
                    <StatBox label="EWMA Latency" value={`${Math.round(p.ewmaLatencyMs)} ms`} />
                    <StatBox label="Consecutive Failures" value={`${p.consecutiveFailures}`} accent={p.consecutiveFailures > 0 ? 'var(--danger)' : undefined} />
                    <StatBox label="Lifetime Requests" value={`${p.totalRequests}`} />
                  </div>
                  <div style={{ fontSize: 11, fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.05em', color: 'var(--text-faint)', marginBottom: 6 }}>
                    Latency History (Avg vs P95 ms)
                  </div>
                  <div style={{ height: 96, background: 'var(--bg-subtle)', borderRadius: 8, padding: '6px 8px', border: '1px solid var(--border-subtle)' }}>
                    <ResponsiveContainer width="100%" height="100%">
                      <LineChart data={metrics}>
                        <XAxis dataKey="idx" hide />
                        <YAxis hide domain={['auto', 'auto']} />
                        <Tooltip contentStyle={{ fontSize: 11, borderRadius: 8 }} />
                        <Line type="monotone" dataKey="avg" name="Avg ms" stroke={color} strokeWidth={2} dot={false} />
                        <Line type="monotone" dataKey="p95" name="P95 ms" stroke="#94a3b8" strokeDasharray="3 3" strokeWidth={1.5} dot={false} />
                      </LineChart>
                    </ResponsiveContainer>
                  </div>
                </div>

                {/* Circuit Breaker State Controls */}
                <div style={{ borderLeft: '1px solid var(--border-subtle)', paddingLeft: 20 }}>
                  <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--text-primary)', display: 'flex', alignItems: 'center', gap: 6, marginBottom: 8 }}>
                    <ShieldAlert size={14} color="var(--brand)" /> Circuit Breaker Override
                  </div>
                  <p style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 14, lineHeight: 1.5 }}>
                    Force state transitions to observe instant traffic draining (<code className="mono">OPEN</code>), canary probing (<code className="mono">HALF_OPEN</code>), or full recovery (<code className="mono">RESET</code>).
                  </p>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                    <button className="btn btn-danger btn-sm" onClick={() => handleCircuit(p.code, 'OPEN')} disabled={isBusy}>
                      Force OPEN
                    </button>
                    <button className="btn btn-secondary btn-sm" onClick={() => handleCircuit(p.code, 'HALF_OPEN')} disabled={isBusy}>
                      Set HALF-OPEN
                    </button>
                    <button className="btn btn-success btn-sm" onClick={() => handleCircuit(p.code, 'CLOSE')} disabled={isBusy}>
                      Force CLOSE
                    </button>
                    <button className="btn btn-secondary btn-sm" onClick={() => handleCircuit(p.code, 'RESET')} disabled={isBusy}>
                      Reset Metrics
                    </button>
                  </div>
                </div>

                {/* Chaos Fault Injection */}
                <div style={{ borderLeft: '1px solid var(--border-subtle)', paddingLeft: 20 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
                    <span style={{ fontSize: 12, fontWeight: 700, display: 'flex', alignItems: 'center', gap: 6 }}>
                      <Flame size={14} color="var(--danger)" /> Chaos Fault Injection
                    </span>
                    <label className="switch danger">
                      <input
                        type="checkbox"
                        checked={p.chaos.forceOutage}
                        onChange={(e) => handleChaos(p.code, { ...p.chaos, forceOutage: e.target.checked })}
                        disabled={isBusy}
                      />
                      <span className="switch-track" />
                      Outage (503)
                    </label>
                  </div>

                  <div style={{ display: 'flex', flexDirection: 'column', gap: 11 }}>
                    <div className="slider-row">
                      <div className="slider-head">
                        <span>Injected 5xx Failure Rate</span>
                        <strong>{Math.round(p.chaos.failureRate * 100)}%</strong>
                      </div>
                      <input
                        type="range" min={0} max={100} step={5}
                        value={Math.round(p.chaos.failureRate * 100)}
                        onChange={(e) => handleChaos(p.code, { ...p.chaos, failureRate: Number(e.target.value) / 100 })}
                      />
                    </div>

                    <div className="slider-row">
                      <div className="slider-head">
                        <span>Injected Timeout Rate</span>
                        <strong>{Math.round(p.chaos.timeoutRate * 100)}%</strong>
                      </div>
                      <input
                        type="range" min={0} max={100} step={5}
                        value={Math.round(p.chaos.timeoutRate * 100)}
                        onChange={(e) => handleChaos(p.code, { ...p.chaos, timeoutRate: Number(e.target.value) / 100 })}
                      />
                    </div>

                    <div className="slider-row">
                      <div className="slider-head">
                        <span>Extra Artificial Latency</span>
                        <strong>+{p.chaos.extraLatencyMs} ms</strong>
                      </div>
                      <input
                        type="range" min={0} max={1500} step={50}
                        value={p.chaos.extraLatencyMs}
                        onChange={(e) => handleChaos(p.code, { ...p.chaos, extraLatencyMs: Number(e.target.value) })}
                      />
                    </div>
                  </div>
                </div>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

function StatBox({ label, value, accent }: { label: string; value: string; accent?: string }) {
  return (
    <div style={{ background: 'var(--bg-subtle)', border: '1px solid var(--border-subtle)', borderRadius: 8, padding: '8px 11px' }}>
      <div style={{ fontSize: 10.5, color: 'var(--text-faint)', textTransform: 'uppercase', fontWeight: 600 }}>{label}</div>
      <div className="mono tabular" style={{ fontSize: 15, fontWeight: 700, color: accent || 'var(--text-primary)', marginTop: 2 }}>{value}</div>
    </div>
  );
}
