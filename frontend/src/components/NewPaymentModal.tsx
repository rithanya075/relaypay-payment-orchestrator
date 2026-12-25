import React, { useState } from 'react';
import { X, Send, Shuffle } from 'lucide-react';
import type { PaymentTransaction, RoutingStrategy } from '../types';
import { api } from '../services/api';

interface Props {
  open: boolean;
  onClose: () => void;
  onCreated: (tx: PaymentTransaction, isReplay: boolean) => void;
  onError: (msg: string) => void;
}

export function NewPaymentModal({ open, onClose, onCreated, onError }: Props) {
  const [amount, setAmount] = useState('1499.00');
  const [currency, setCurrency] = useState('INR');
  const [method, setMethod] = useState('UPI •• customer@okaxis');
  const [email, setEmail] = useState('customer@bharaticloud.example');
  const [description, setDescription] = useState('Enterprise Cloud Plan Renewal (GST incl.)');
  const [preferredProvider, setPreferredProvider] = useState('');
  const [strategy, setStrategy] = useState<string>('');
  const [idempotencyKey, setIdempotencyKey] = useState(() => `idem_${Math.random().toString(36).slice(2, 12)}`);
  const [simulateDecline, setSimulateDecline] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  if (!open) return null;

  const regenerateKey = () => setIdempotencyKey(`idem_${Math.random().toString(36).slice(2, 12)}`);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cents = Math.round(parseFloat(amount) * 100);
    if (!Number.isFinite(cents) || cents <= 0) {
      onError('Enter a valid positive amount.');
      return;
    }
    setSubmitting(true);
    try {
      const res = await api.createPaymentRaw({
        amountCents: cents,
        currency,
        paymentMethod: method,
        customerEmail: email,
        description,
        preferredProviderCode: preferredProvider || undefined,
        routingStrategy: (strategy || undefined) as RoutingStrategy | undefined,
        simulateDecline
      }, idempotencyKey);

      if (!res.ok) {
        onError(res.body?.message || `HTTP ${res.status}`);
        return;
      }
      onCreated(res.body as PaymentTransaction, res.replayHeader === 'true');
      regenerateKey();
      onClose();
    } catch (err) {
      onError(err instanceof Error ? err.message : 'Payment initiation failed');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="backdrop backdrop-center" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()} role="dialog" aria-label="Initiate simulated payment">
        <div className="modal-header">
          <div>
            <h3 style={{ fontSize: 16.5, fontWeight: 700 }}>Initiate Simulated Payment</h3>
            <p style={{ fontSize: 12.5, color: 'var(--text-muted)', marginTop: 2 }}>
              Executes through adaptive routing, circuit breaker & idempotency pipeline.
            </p>
          </div>
          <button className="btn btn-ghost btn-sm" onClick={onClose}><X size={18} /></button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1.6fr 1fr', gap: 12 }}>
              <div className="field">
                <label htmlFor="np-amount">Amount (₹)</label>
                <input id="np-amount" className="input tabular" type="number" step="0.01" min="1.00" value={amount} onChange={(e) => setAmount(e.target.value)} required />
              </div>
              <div className="field">
                <label htmlFor="np-currency">Currency</label>
                <select id="np-currency" className="select" value={currency} onChange={(e) => setCurrency(e.target.value)}>
                  <option value="INR">INR (₹)</option>
                </select>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <div className="field">
                <label htmlFor="np-method">Tokenized Method</label>
                <select id="np-method" className="select" value={method} onChange={(e) => setMethod(e.target.value)}>
                  <option value="UPI •• customer@okaxis">UPI •• customer@okaxis (Healthy)</option>
                  <option value="UPI •• buyer@ybl">UPI •• buyer@ybl</option>
                  <option value="RuPay •••• 6071">RuPay •••• 6071</option>
                  <option value="VISA •••• 4242">VISA •••• 4242</option>
                  <option value="MASTERCARD •••• 5100">MASTERCARD •••• 5100</option>
                  <option value="NetBanking • HDFC">NetBanking • HDFC</option>
                  <option value="VISA •••• 0002">VISA •••• 0002 (Decline test)</option>
                </select>
              </div>
              <div className="field">
                <label htmlFor="np-email">Customer Email</label>
                <input id="np-email" className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <div className="field">
                <label htmlFor="np-strategy">Routing Strategy Override</label>
                <select id="np-strategy" className="select" value={strategy} onChange={(e) => setStrategy(e.target.value)}>
                  <option value="">Use Active Policy</option>
                  <option value="ADAPTIVE">ADAPTIVE (Weighted)</option>
                  <option value="LOWEST_LATENCY">LOWEST_LATENCY</option>
                  <option value="LOWEST_COST">LOWEST_COST</option>
                  <option value="PRIORITY">PRIORITY</option>
                  <option value="ROUND_ROBIN">ROUND_ROBIN</option>
                </select>
              </div>
              <div className="field">
                <label htmlFor="np-provider">Preferred Provider (Optional)</label>
                <select id="np-provider" className="select" value={preferredProvider} onChange={(e) => setPreferredProvider(e.target.value)}>
                  <option value="">Auto-select via Engine</option>
                  <option value="NOVA_PAY">NovaPay (Stripe-Sim)</option>
                  <option value="VELTRIX">Veltrix (Adyen-Sim)</option>
                  <option value="KINETIX">Kinetix (Razorpay-Sim)</option>
                </select>
              </div>
            </div>

            <div className="field">
              <label htmlFor="np-idem">Idempotency-Key Header</label>
              <div style={{ display: 'flex', gap: 8 }}>
                <input id="np-idem" className="input mono" style={{ flex: 1 }} value={idempotencyKey} onChange={(e) => setIdempotencyKey(e.target.value)} required />
                <button type="button" className="btn btn-secondary btn-sm" onClick={regenerateKey} title="Generate new key">
                  <Shuffle size={14} />
                </button>
              </div>
            </div>

            <div className="field">
              <label htmlFor="np-desc">Description</label>
              <input id="np-desc" className="input" value={description} onChange={(e) => setDescription(e.target.value)} />
            </div>

            <label className="switch">
              <input type="checkbox" checked={simulateDecline} onChange={(e) => setSimulateDecline(e.target.checked)} />
              <span className="switch-track" />
              Simulate issuer decline (<code>INSUFFICIENT_FUNDS</code> — verifies no failover & no circuit trip)
            </label>
          </div>

          <div className="modal-footer">
            <button type="button" className="btn btn-secondary" onClick={onClose}>Cancel</button>
            <button type="submit" className="btn btn-primary" disabled={submitting}>
              <Send size={14} /> {submitting ? 'Processing…' : 'Execute Payment'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
