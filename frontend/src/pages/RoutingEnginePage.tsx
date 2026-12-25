import React, { useEffect, useState } from 'react';
import { Play, Save, SlidersHorizontal } from 'lucide-react';
import type { ProviderScore, RoutingRule, RoutingStrategy } from '../types';
import { api, formatMoney, providerColor, providerLabel } from '../services/api';
import { CircuitBadge } from '../components/StatusBadge';

interface Props {
  onNotify: (msg: string, type?: 'success' | 'error') => void;
}

const STRATEGIES: { value: RoutingStrategy; label: string; desc: string }[] = [
  { value: 'ADAPTIVE', label: 'Adaptive Weighted', desc: 'Balances success rate, EWMA latency, health, cost & currency affinity.' },
  { value: 'LOWEST_LATENCY', label: 'Lowest Latency', desc: 'Prioritizes fastest live EWMA response times.' },
  { value: 'LOWEST_COST', label: 'Lowest Cost', desc: 'Minimizes estimated processing fee per transaction.' },
  { value: 'PRIORITY', label: 'Static Priority', desc: 'Routes strictly by configured provider priority order.' },
  { value: 'ROUND_ROBIN', label: 'Round Robin', desc: 'Spreads traffic evenly across all eligible healthy providers.' }
];

export function RoutingEnginePage({ onNotify }: Props) {
  const [rule, setRule] = useState<RoutingRule | null>(null);
  const [simAmount, setSimAmount] = useState('1999.00');
  const [simCurrency, setSimCurrency] = useState('INR');
  const [simScores, setSimScores] = useState<ProviderScore[]>([]);
  const [saving, setSaving] = useState(false);

  const load = async () => {
    const cfg = await api.getRoutingConfig();
    setRule(cfg);
    const scores = await api.simulateRouting({ amountCents: 199900, currency: 'INR' });
    setSimScores(scores);
  };

  useEffect(() => {
    load();
  }, []);

  const runSimulation = async (overrideStrategy?: RoutingStrategy) => {
    const cents = Math.max(100, Math.round(parseFloat(simAmount || '100') * 100));
    const scores = await api.simulateRouting({
      amountCents: cents,
      currency: simCurrency,
      strategy: overrideStrategy ?? rule?.strategy
    });
    setSimScores(scores);
  };

  const handleSave = async () => {
    if (!rule) return;
    setSaving(true);
    try {
      const updated = await api.updateRoutingConfig(rule);
      setRule(updated);
      await runSimulation(updated.strategy);
      onNotify('Adaptive routing & resilience policy saved.', 'success');
    } catch (e) {
      onNotify(e instanceof Error ? e.message : 'Save failed', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (!rule) return <div style={{ padding: 24, color: 'var(--text-muted)' }}>Loading routing policy…</div>;

  const weightSum = rule.weightSuccessRate + rule.weightLatency + rule.weightHealth + rule.weightCost + rule.weightAffinity;

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>Adaptive Routing Engine</h1>
          <p>Tune the multi-factor scoring formula, retry backoff schedule, circuit breaker thresholds, and dry-run routing decisions.</p>
        </div>
        <button className="btn btn-primary" onClick={handleSave} disabled={saving}>
          <Save size={15} /> {saving ? 'Saving…' : 'Save Active Policy'}
        </button>
      </div>

      <div className="grid-2-1">
        {/* Left: Strategy + Weights + Resilience */}
        <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div className="card">
            <div className="card-header">
              <div>
                <div className="card-title">Routing Strategy</div>
                <div className="card-subtitle">Select how RelayPay ranks healthy providers on every payment</div>
              </div>
              <SlidersHorizontal size={15} color="var(--text-faint)" />
            </div>
            <div className="card-pad" style={{ display: 'grid', gridTemplateColumns: 'repeat(2, 1fr)', gap: 10 }}>
              {STRATEGIES.map((s) => {
                const active = rule.strategy === s.value;
                return (
                  <button
                    key={s.value}
                    type="button"
                    onClick={() => setRule({ ...rule, strategy: s.value })}
                    style={{
                      textAlign: 'left',
                      padding: '12px 14px',
                      borderRadius: 10,
                      border: `1.5px solid ${active ? 'var(--brand)' : 'var(--border-subtle)'}`,
                      background: active ? 'var(--brand-soft)' : 'var(--bg-subtle)',
                      cursor: 'pointer',
                      transition: 'all 0.14s ease'
                    }}
                  >
                    <div style={{ fontWeight: 700, fontSize: 13.5, color: active ? 'var(--brand)' : 'var(--text-primary)' }}>
                      {s.label}
                    </div>
                    <div style={{ fontSize: 11.5, color: 'var(--text-muted)', marginTop: 3, lineHeight: 1.4 }}>
                      {s.desc}
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div>
                <div className="card-title">Multi-Factor Scoring Weights</div>
                <div className="card-subtitle">Automatically normalized during ranking · current sum {weightSum.toFixed(2)}</div>
              </div>
            </div>
            <div className="card-pad" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <WeightSlider label="Success Rate Weight (w_sr)" value={rule.weightSuccessRate} onChange={(v) => setRule({ ...rule, weightSuccessRate: v })} />
              <WeightSlider label="Latency Score Weight (w_lat)" value={rule.weightLatency} onChange={(v) => setRule({ ...rule, weightLatency: v })} />
              <WeightSlider label="Health Status Weight (w_h)" value={rule.weightHealth} onChange={(v) => setRule({ ...rule, weightHealth: v })} />
              <WeightSlider label="Transaction Fee Weight (w_cost)" value={rule.weightCost} onChange={(v) => setRule({ ...rule, weightCost: v })} />
              <WeightSlider label="Currency Affinity Weight (w_aff)" value={rule.weightAffinity} onChange={(v) => setRule({ ...rule, weightAffinity: v })} />
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div>
                <div className="card-title">Retry Backoff & Circuit Breaker Thresholds</div>
                <div className="card-subtitle">Controls fault isolation speed and exponential backoff jitter</div>
              </div>
            </div>
            <div className="card-pad" style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 12 }}>
              <NumberField label="Max Retries" value={rule.maxRetries} onChange={(v) => setRule({ ...rule, maxRetries: v })} />
              <NumberField label="Base Backoff (ms)" value={rule.baseBackoffMs} onChange={(v) => setRule({ ...rule, baseBackoffMs: v })} />
              <NumberField label="Max Backoff (ms)" value={rule.maxBackoffMs} onChange={(v) => setRule({ ...rule, maxBackoffMs: v })} />
              <NumberField label="CB Fail Threshold" value={rule.cbFailureThreshold} onChange={(v) => setRule({ ...rule, cbFailureThreshold: v })} />
              <NumberField label="CB Open Window (s)" value={rule.cbOpenDurationSec} onChange={(v) => setRule({ ...rule, cbOpenDurationSec: v })} />
              <NumberField label="Half-Open Probes" value={rule.cbHalfOpenProbes} onChange={(v) => setRule({ ...rule, cbHalfOpenProbes: v })} />
            </div>
          </div>
        </div>

        {/* Right: Dry-Run Live Score Simulator */}
        <div className="card" style={{ alignSelf: 'start' }}>
          <div className="card-header">
            <div>
              <div className="card-title">Live Scoring Simulator</div>
              <div className="card-subtitle">Dry-run ranking against real-time provider state</div>
            </div>
          </div>
          <div className="card-pad" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1.4fr 1fr', gap: 10 }}>
              <div className="field">
                <label>Amount (₹)</label>
                <input className="input tabular" type="number" step="100" value={simAmount} onChange={(e) => setSimAmount(e.target.value)} />
              </div>
              <div className="field">
                <label>Currency</label>
                <select className="select" value={simCurrency} onChange={(e) => setSimCurrency(e.target.value)}>
                  <option value="INR">INR (₹)</option>
                </select>
              </div>
            </div>
            <button className="btn btn-secondary btn-sm" onClick={() => runSimulation()}>
              <Play size={13} /> Simulate Decision
            </button>

            <div className="divider" style={{ margin: '4px 0' }} />

            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              {simScores.map((s, idx) => (
                <div
                  key={s.providerCode}
                  style={{
                    background: idx === 0 && s.eligible ? 'var(--brand-soft)' : 'var(--bg-subtle)',
                    border: `1px solid ${idx === 0 && s.eligible ? 'var(--brand-border)' : 'var(--border-subtle)'}`,
                    borderRadius: 10,
                    padding: 13
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <span className="mono" style={{ fontWeight: 700, fontSize: 11.5, color: 'var(--text-faint)' }}>#{idx + 1}</span>
                      <span style={{ fontWeight: 700, color: providerColor(s.providerCode) }}>{providerLabel(s.providerCode)}</span>
                      {idx === 0 && s.eligible && <span className="badge badge-brand" style={{ fontSize: 10 }}>Winner</span>}
                    </div>
                    <CircuitBadge state={s.circuitState} />
                  </div>

                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: 6 }}>
                    <span className="mono tabular" style={{ fontSize: 20, fontWeight: 800 }}>
                      {s.totalScore.toFixed(3)}
                    </span>
                    <span style={{ fontSize: 11.5, color: 'var(--text-muted)' }}>
                      Est fee {formatMoney(s.estimatedFeeCents, simCurrency)}
                    </span>
                  </div>

                  <div className="bar-track" style={{ marginBottom: 8 }}>
                    <div
                      className="bar-fill"
                      style={{
                        width: `${Math.min(100, s.totalScore * 100)}%`,
                        background: s.eligible ? providerColor(s.providerCode) : 'var(--danger-dot)'
                      }}
                    />
                  </div>

                  <div style={{ fontSize: 11, color: 'var(--text-secondary)', display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 4 }}>
                    <span>SR {(s.successRateScore * 100).toFixed(0)}%</span>
                    <span>LAT {(s.latencyScore * 100).toFixed(0)}%</span>
                    <span>COST {(s.costScore * 100).toFixed(0)}%</span>
                  </div>
                  <div style={{ fontSize: 11.5, color: 'var(--text-muted)', marginTop: 6 }}>{s.reason}</div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function WeightSlider({ label, value, onChange }: { label: string; value: number; onChange: (v: number) => void }) {
  return (
    <div className="slider-row">
      <div className="slider-head">
        <span>{label}</span>
        <strong>{Math.round(value * 100)}% ({value.toFixed(2)})</strong>
      </div>
      <input type="range" min={0} max={100} step={5} value={Math.round(value * 100)} onChange={(e) => onChange(Number(e.target.value) / 100)} />
    </div>
  );
}

function NumberField({ label, value, onChange }: { label: string; value: number; onChange: (v: number) => void }) {
  return (
    <div className="field">
      <label>{label}</label>
      <input className="input mono tabular" type="number" value={value} onChange={(e) => onChange(Number(e.target.value))} />
    </div>
  );
}
