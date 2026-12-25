import React, { useState } from 'react';
import { AlertTriangle, Copy, Repeat, Send, Shuffle, Zap } from 'lucide-react';
import { api, formatMoney } from '../services/api';

interface Props {
  onRefresh: () => void;
  onNotify: (msg: string, type?: 'success' | 'error') => void;
}

export function ApiPlaygroundPage({ onRefresh, onNotify }: Props) {
  const [idemKey, setIdemKey] = useState(`play_${Math.random().toString(36).slice(2, 10)}`);
  const [amountCents, setAmountCents] = useState(149900);
  const [currency, setCurrency] = useState('INR');
  const [paymentMethod, setPaymentMethod] = useState('UPI •• demo@okaxis');
  const [preferredProvider, setPreferredProvider] = useState('');
  const [response, setResponse] = useState<{
    status: number;
    replayHeader: string | null;
    correlationId: string | null;
    body: unknown;
  } | null>(null);
  const [sending, setSending] = useState(false);

  const sendRequest = async (overrideAmount?: number, overrideKey?: string) => {
    setSending(true);
    try {
      const res = await api.createPaymentRaw({
        amountCents: overrideAmount ?? amountCents,
        currency,
        paymentMethod,
        customerEmail: 'playground@relaypay.in',
        description: 'Interactive INR API & Idempotency Test',
        preferredProviderCode: preferredProvider || undefined
      }, overrideKey ?? idemKey);

      setResponse(res);
      if (res.status === 409) {
        onNotify('409 Conflict — Idempotency fingerprint mismatch caught!', 'error');
      } else if (res.replayHeader === 'true') {
        onNotify('200 OK — Idempotent replay served (zero duplicate charge).', 'success');
      } else {
        onNotify(`${res.status} Created — New orchestrated payment recorded.`, 'success');
      }
      onRefresh();
    } catch (e) {
      onNotify(e instanceof Error ? e.message : 'Request failed', 'error');
    } finally {
      setSending(false);
    }
  };

  const curlSnippet = `curl -X POST http://localhost:8080/api/v1/payments \\
  -H "Content-Type: application/json" \\
  -H "Idempotency-Key: ${idemKey}" \\
  -d '{
    "amountCents": ${amountCents},
    "currency": "${currency}",
    "paymentMethod": "${paymentMethod}"${preferredProvider ? `,\n    "preferredProviderCode": "${preferredProvider}"` : ''}
  }'`;

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>API & Idempotency Playground</h1>
          <p>Interactively verify duplicate-payment prevention, payload fingerprint conflict detection (<code className="mono">409</code>), and live response headers.</p>
        </div>
        <button className="btn btn-secondary" onClick={async () => {
          setSending(true);
          try {
            const b = await api.fireBurst(12);
            onNotify(`Burst complete: ${b.succeeded}/${b.totalSent} succeeded (${b.failoversUsed} failovers).`, 'success');
            onRefresh();
          } finally { setSending(false); }
        }} disabled={sending}>
          <Zap size={15} /> Fire 12-Tx Load Burst
        </button>
      </div>

      <div className="grid-2">
        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">POST /api/v1/payments</div>
              <div className="card-subtitle">Configure payload & test duplicate replay behavior</div>
            </div>
            <span className="badge badge-brand mono">REST v1</span>
          </div>
          <div className="card-pad" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div className="field">
              <label>Idempotency-Key Header</label>
              <div style={{ display: 'flex', gap: 8 }}>
                <input className="input mono" style={{ flex: 1 }} value={idemKey} onChange={(e) => setIdemKey(e.target.value)} />
                <button className="btn btn-secondary btn-sm" onClick={() => setIdemKey(`play_${Math.random().toString(36).slice(2, 10)}`)}>
                  <Shuffle size={14} /> New Key
                </button>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <div className="field">
                <label>Amount (paise — 100 = ₹1) · {formatMoney(amountCents, currency)}</label>
                <input className="input mono tabular" type="number" value={amountCents} onChange={(e) => setAmountCents(Number(e.target.value))} />
              </div>
              <div className="field">
                <label>Currency</label>
                <select className="select" value={currency} onChange={(e) => setCurrency(e.target.value)}>
                  <option value="INR">INR (₹)</option>
                </select>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <div className="field">
                <label>Payment Method</label>
                <select className="select" value={paymentMethod} onChange={(e) => setPaymentMethod(e.target.value)}>
                  <option value="UPI •• demo@okaxis">UPI •• demo@okaxis</option>
                  <option value="RuPay •••• 6071">RuPay •••• 6071</option>
                  <option value="VISA •••• 4242">VISA •••• 4242</option>
                  <option value="MASTERCARD •••• 5100">MASTERCARD •••• 5100</option>
                  <option value="NetBanking • HDFC">NetBanking • HDFC</option>
                  <option value="VISA •••• 0002">VISA •••• 0002 (Decline)</option>
                </select>
              </div>
              <div className="field">
                <label>Preferred Provider</label>
                <select className="select" value={preferredProvider} onChange={(e) => setPreferredProvider(e.target.value)}>
                  <option value="">Adaptive Auto</option>
                  <option value="NOVA_PAY">NOVA_PAY</option>
                  <option value="VELTRIX">VELTRIX</option>
                  <option value="KINETIX">KINETIX</option>
                </select>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginTop: 4 }}>
              <button className="btn btn-primary" onClick={() => sendRequest()} disabled={sending}>
                <Send size={14} /> Send Payment
              </button>
              <button className="btn btn-success" onClick={() => sendRequest()} disabled={sending}>
                <Repeat size={14} /> Replay Exact Key
              </button>
              <button className="btn btn-danger" style={{ gridColumn: '1 / -1' }} onClick={() => sendRequest(amountCents + 50000)} disabled={sending}>
                <AlertTriangle size={14} /> Mutate Amount (+₹500) + Same Key (Expect 409 Conflict)
              </button>
            </div>

            <div className="divider" style={{ margin: '4px 0' }} />

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: 11.5, fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.05em', color: 'var(--text-faint)' }}>
                Generated cURL Command
              </span>
              <button className="btn btn-ghost btn-xs" onClick={() => { navigator.clipboard?.writeText(curlSnippet); onNotify('Copied cURL command', 'success'); }}>
                <Copy size={12} /> Copy
              </button>
            </div>
            <pre className="code-block" style={{ maxHeight: 165 }}>{curlSnippet}</pre>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <div className="card-title">Live HTTP Response</div>
              <div className="card-subtitle">Status code, idempotency replay flag & correlation ID</div>
            </div>
            {response && (
              <span className={`badge mono ${response.status >= 400 ? 'badge-danger' : response.replayHeader === 'true' ? 'badge-recovered' : 'badge-success'}`}>
                HTTP {response.status}
              </span>
            )}
          </div>
          <div className="card-pad" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            {!response ? (
              <div style={{ padding: '60px 20px', textAlign: 'center', color: 'var(--text-muted)', fontSize: 13 }}>
                Click <strong>Send Payment</strong> to execute a live request against Spring Boot, then click <strong>Replay Exact Key</strong> to verify zero duplicate charges.
              </div>
            ) : (
              <>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                  <div style={{ background: 'var(--bg-subtle)', border: '1px solid var(--border-subtle)', borderRadius: 8, padding: '10px 12px' }}>
                    <div style={{ fontSize: 10.5, fontWeight: 700, color: 'var(--text-faint)', textTransform: 'uppercase' }}>X-Idempotent-Replay</div>
                    <div className="mono" style={{ fontSize: 13.5, fontWeight: 700, color: response.replayHeader === 'true' ? 'var(--recovered)' : 'var(--text-primary)', marginTop: 2 }}>
                      {response.replayHeader ?? 'null'}
                    </div>
                  </div>
                  <div style={{ background: 'var(--bg-subtle)', border: '1px solid var(--border-subtle)', borderRadius: 8, padding: '10px 12px' }}>
                    <div style={{ fontSize: 10.5, fontWeight: 700, color: 'var(--text-faint)', textTransform: 'uppercase' }}>X-Correlation-Id</div>
                    <div className="mono" style={{ fontSize: 13.5, fontWeight: 700, marginTop: 2 }}>
                      {response.correlationId ?? '—'}
                    </div>
                  </div>
                </div>
                <pre className="code-block" style={{ maxHeight: 410 }}>
                  {JSON.stringify(response.body, null, 2)}
                </pre>
              </>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
