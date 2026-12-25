import React, { useEffect, useState } from 'react';
import { RefreshCw, Search, Plus } from 'lucide-react';
import type { PagedResponse, PaymentTransaction } from '../types';
import { api, formatMoney, formatRelative, providerColor, providerLabel } from '../services/api';
import { PaymentStatusBadge } from '../components/StatusBadge';

interface Props {
  refreshKey: number;
  onSelectTx: (tx: PaymentTransaction) => void;
  onNewPayment: () => void;
}

export function TransactionsPage({ refreshKey, onSelectTx, onNewPayment }: Props) {
  const [data, setData] = useState<PagedResponse<PaymentTransaction> | null>(null);
  const [status, setStatus] = useState('');
  const [provider, setProvider] = useState('');
  const [currency, setCurrency] = useState('');
  const [failoverOnly, setFailoverOnly] = useState(false);
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(false);

  const load = async () => {
    setLoading(true);
    try {
      const res = await api.listPayments({
        status: status || undefined,
        provider: provider || undefined,
        currency: currency || undefined,
        failoverOnly,
        search: search || undefined,
        page,
        size: 14
      });
      setData(res);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [status, provider, currency, failoverOnly, page, refreshKey]);

  const handleSearch = (e: React.FormEvent) => {
    e.preventDefault();
    setPage(0);
    load();
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>Transactions Ledger</h1>
          <p>Searchable immutable ledger of simulated payments, attempts, idempotency keys, and failover paths.</p>
        </div>
        <button className="btn btn-primary" onClick={onNewPayment}>
          <Plus size={15} /> New Payment
        </button>
      </div>

      <div className="card">
        <div className="card-header" style={{ flexWrap: 'wrap', gap: 10 }}>
          <form onSubmit={handleSearch} className="toolbar" style={{ flex: 1 }}>
            <div style={{ position: 'relative', minWidth: 230 }}>
              <Search size={14} style={{ position: 'absolute', left: 10, top: 10, color: 'var(--text-faint)' }} />
              <input
                className="input"
                style={{ paddingLeft: 30, width: '100%' }}
                placeholder="Search order, idem key, email…"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </div>

            <select className="select" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
              <option value="">All Statuses</option>
              <option value="SUCCEEDED">Succeeded</option>
              <option value="RECOVERED">Recovered</option>
              <option value="RECOVERING">Recovering</option>
              <option value="FAILED">Failed</option>
              <option value="CANCELLED">Cancelled</option>
            </select>

            <select className="select" value={provider} onChange={(e) => { setProvider(e.target.value); setPage(0); }}>
              <option value="">All Providers</option>
              <option value="NOVA_PAY">NovaPay</option>
              <option value="VELTRIX">Veltrix</option>
              <option value="KINETIX">Kinetix</option>
            </select>

            <select className="select" value={currency} onChange={(e) => { setCurrency(e.target.value); setPage(0); }}>
              <option value="">All Currencies</option>
              <option value="INR">INR (₹)</option>
            </select>

            <label className="switch">
              <input type="checkbox" checked={failoverOnly} onChange={(e) => { setFailoverOnly(e.target.checked); setPage(0); }} />
              <span className="switch-track" />
              Failover only
            </label>
          </form>

          <button className="btn btn-secondary btn-sm" onClick={load} disabled={loading}>
            <RefreshCw size={13} /> Refresh
          </button>
        </div>

        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Order Reference</th>
                <th>Status</th>
                <th>Routed Provider</th>
                <th>Method</th>
                <th className="text-right">Amount</th>
                <th className="text-right">Attempts</th>
                <th className="text-right">Latency</th>
                <th>Timestamp</th>
              </tr>
            </thead>
            <tbody>
              {(data?.items ?? []).length === 0 ? (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', padding: 36, color: 'var(--text-muted)' }}>
                    {loading ? 'Loading transactions…' : 'No transactions match your current filters.'}
                  </td>
                </tr>
              ) : (
                (data?.items ?? []).map((tx) => (
                  <tr key={tx.id} className="clickable" onClick={() => onSelectTx(tx)}>
                    <td>
                      <div className="mono" style={{ fontWeight: 600 }}>{tx.orderReference}</div>
                      <div className="mono" style={{ fontSize: 11, color: 'var(--text-faint)' }}>{tx.idempotencyKey}</div>
                    </td>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                        <PaymentStatusBadge status={tx.status} />
                        {tx.failoverUsed && <span className="badge badge-recovered">Failover</span>}
                      </div>
                    </td>
                    <td>
                      <span style={{ fontWeight: 600, color: providerColor(tx.selectedProviderCode) }}>
                        {providerLabel(tx.selectedProviderCode)}
                      </span>
                      <div style={{ fontSize: 11, color: 'var(--text-faint)' }}>{tx.routingStrategy}</div>
                    </td>
                    <td style={{ color: 'var(--text-secondary)' }}>
                      <div>{tx.paymentMethod}</div>
                      <div style={{ fontSize: 11.5, color: 'var(--text-faint)' }}>{tx.customerEmailMasked}</div>
                    </td>
                    <td className="text-right mono tabular" style={{ fontWeight: 700 }}>
                      {formatMoney(tx.amountCents, tx.currency)}
                    </td>
                    <td className="text-right mono tabular">{tx.attemptCount}</td>
                    <td className="text-right mono tabular" style={{ color: 'var(--text-muted)' }}>{tx.processingTimeMs} ms</td>
                    <td style={{ color: 'var(--text-muted)', fontSize: 12 }}>{formatRelative(tx.createdAt)}</td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <div className="card-header" style={{ borderBottom: 'none', borderTop: '1px solid var(--border-subtle)', padding: '12px 20px' }}>
          <span style={{ fontSize: 12.5, color: 'var(--text-muted)' }}>
            Showing {data?.items.length ?? 0} of {data?.totalElements ?? 0} transactions
          </span>
          <div className="toolbar">
            <button className="btn btn-secondary btn-xs" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
              Previous
            </button>
            <span className="mono" style={{ fontSize: 12 }}>
              Page {(data?.page ?? 0) + 1} / {Math.max(1, data?.totalPages ?? 1)}
            </span>
            <button
              className="btn btn-secondary btn-xs"
              disabled={!data || page + 1 >= data.totalPages}
              onClick={() => setPage((p) => p + 1)}
            >
              Next
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
