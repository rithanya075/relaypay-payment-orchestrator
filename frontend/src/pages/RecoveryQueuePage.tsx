import React, { useEffect, useState } from 'react';
import { RefreshCw, Play, RotateCcw } from 'lucide-react';
import type { RecoveryJob } from '../types';
import { api, formatMoney, formatRelative, providerLabel } from '../services/api';
import { RecoveryStatusBadge } from '../components/StatusBadge';

interface Props {
  refreshKey: number;
  onRefresh: () => void;
  onNotify: (msg: string, type?: 'success' | 'error') => void;
}

export function RecoveryQueuePage({ refreshKey, onRefresh, onNotify }: Props) {
  const [jobs, setJobs] = useState<RecoveryJob[]>([]);
  const [filter, setFilter] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);

  const load = async () => {
    const res = await api.listRecoveryJobs(filter || undefined);
    setJobs(res);
  };

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filter, refreshKey]);

  const handleRetry = async (job: RecoveryJob) => {
    setBusyId(job.id);
    try {
      const tx = await api.retryRecoveryJob(job.id);
      onNotify(`Recovery for ${tx.orderReference}: ${tx.status}`, tx.status === 'RECOVERED' || tx.status === 'SUCCEEDED' ? 'success' : 'error');
      await load();
      onRefresh();
    } catch (e) {
      onNotify(e instanceof Error ? e.message : 'Recovery retry failed', 'error');
    } finally {
      setBusyId(null);
    }
  };

  const handleProcessDue = async () => {
    setBusyId('ALL');
    try {
      const res = await api.processDueRecoveries();
      onNotify(`Processed ${res.processedCount} due recovery job(s).`, 'success');
      await load();
      onRefresh();
    } finally {
      setBusyId(null);
    }
  };

  const counts = {
    pending: jobs.filter((j) => j.status === 'PENDING').length,
    succeeded: jobs.filter((j) => j.status === 'SUCCEEDED').length,
    dead: jobs.filter((j) => j.status === 'DEAD_LETTER').length
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>Recovery & Dead-Letter Queue</h1>
          <p>Automated exponential-backoff retries and one-click failover recovery for transiently failed transactions.</p>
        </div>
        <div className="toolbar">
          <button className="btn btn-secondary" onClick={load}>
            <RefreshCw size={14} /> Refresh
          </button>
          <button className="btn btn-primary" onClick={handleProcessDue} disabled={busyId === 'ALL'}>
            <Play size={14} /> Run Recovery Worker Now
          </button>
        </div>
      </div>

      <div className="kpi-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
        <div className="kpi-card">
          <div className="kpi-label">Scheduled / Pending</div>
          <div className="kpi-value tabular" style={{ color: 'var(--warning)' }}>{counts.pending}</div>
          <div className="kpi-foot">Awaiting automated backoff retry</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">Recovered Successfully</div>
          <div className="kpi-value tabular" style={{ color: 'var(--recovered)' }}>{counts.succeeded}</div>
          <div className="kpi-foot">Rescued via healthy fallback provider</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">Dead-Letter Queue</div>
          <div className="kpi-value tabular" style={{ color: 'var(--danger)' }}>{counts.dead}</div>
          <div className="kpi-foot">Exhausted max retries — operator review</div>
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="segmented">
            {['', 'PENDING', 'SUCCEEDED', 'DEAD_LETTER'].map((s) => (
              <button key={s} className={filter === s ? 'active' : ''} onClick={() => setFilter(s)}>
                {s === '' ? 'All Jobs' : s.replace('_', ' ')}
              </button>
            ))}
          </div>
          <span style={{ fontSize: 12.5, color: 'var(--text-muted)' }}>{jobs.length} records</span>
        </div>

        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Order</th>
                <th>Status</th>
                <th className="text-right">Amount</th>
                <th>Last Provider / Error</th>
                <th>Retries</th>
                <th>Note</th>
                <th>Updated</th>
                <th className="text-right">Action</th>
              </tr>
            </thead>
            <tbody>
              {jobs.length === 0 ? (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', padding: 36, color: 'var(--text-muted)' }}>
                    No recovery jobs in this filter view. Inject an outage across providers to test automated queuing!
                  </td>
                </tr>
              ) : (
                jobs.map((j) => (
                  <tr key={j.id}>
                    <td className="mono" style={{ fontWeight: 600 }}>{j.orderReference}</td>
                    <td><RecoveryStatusBadge status={j.status} /></td>
                    <td className="text-right mono tabular" style={{ fontWeight: 600 }}>
                      {formatMoney(j.amountCents, j.currency)}
                    </td>
                    <td>
                      <div style={{ fontWeight: 600 }}>{providerLabel(j.lastProviderCode)}</div>
                      <div className="mono" style={{ fontSize: 11, color: 'var(--danger)' }}>{j.lastErrorCode || '—'}</div>
                    </td>
                    <td className="mono tabular">{j.retryCount} / {j.maxRetries}</td>
                    <td style={{ fontSize: 12, color: 'var(--text-secondary)', maxWidth: 260 }}>{j.resolutionNote}</td>
                    <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatRelative(j.updatedAt)}</td>
                    <td className="text-right">
                      {j.status !== 'SUCCEEDED' && (
                        <button className="btn btn-secondary btn-xs" onClick={() => handleRetry(j)} disabled={busyId === j.id}>
                          <RotateCcw size={12} /> {busyId === j.id ? 'Retrying…' : 'Recover'}
                        </button>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
