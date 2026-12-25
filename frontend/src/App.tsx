import React, { useCallback, useEffect, useState } from 'react';
import {
  BarChart3,
  Cpu,
  Layers,
  LayoutDashboard,
  ListChecks,
  Plus,
  RefreshCw,
  ShieldCheck,
  Terminal,
  Waypoints
} from 'lucide-react';
import type { AuditLog, OverviewMetrics, PaymentProvider, PaymentTransaction, TrendPoint } from './types';
import { api } from './services/api';
import { OverviewPage } from './pages/OverviewPage';
import { TransactionsPage } from './pages/TransactionsPage';
import { ProvidersPage } from './pages/ProvidersPage';
import { RoutingEnginePage } from './pages/RoutingEnginePage';
import { RecoveryQueuePage } from './pages/RecoveryQueuePage';
import { AnalyticsPage } from './pages/AnalyticsPage';
import { ApiPlaygroundPage } from './pages/ApiPlaygroundPage';
import { TransactionDrawer } from './components/TransactionDrawer';
import { NewPaymentModal } from './components/NewPaymentModal';

type PageId = 'overview' | 'transactions' | 'providers' | 'routing' | 'recovery' | 'analytics' | 'playground';

interface Toast {
  id: number;
  msg: string;
  type: 'success' | 'error' | 'info';
}

export function App() {
  const [page, setPage] = useState<PageId>('overview');
  const [overview, setOverview] = useState<OverviewMetrics | null>(null);
  const [trends, setTrends] = useState<TrendPoint[]>([]);
  const [providers, setProviders] = useState<PaymentProvider[]>([]);
  const [recentTx, setRecentTx] = useState<PaymentTransaction[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLog[]>([]);
  const [selectedTx, setSelectedTx] = useState<PaymentTransaction | null>(null);
  const [newPaymentOpen, setNewPaymentOpen] = useState(false);
  const [refreshKey, setRefreshKey] = useState(0);
  const [bursting, setBursting] = useState(false);
  const [drawerBusy, setDrawerBusy] = useState(false);
  const [toasts, setToasts] = useState<Toast[]>([]);
  const [online, setOnline] = useState(true);

  const notify = useCallback((msg: string, type: 'success' | 'error' | 'info' = 'info') => {
    const id = Date.now() + Math.random();
    setToasts((prev) => [...prev, { id, msg, type }]);
    setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), 3600);
  }, []);

  const refreshAll = useCallback(async () => {
    try {
      const [ov, tr, pr, txPage, logs] = await Promise.all([
        api.getOverview(24),
        api.getTrends(24),
        api.listProviders(),
        api.listPayments({ page: 0, size: 12 }),
        api.getAuditLogs(30)
      ]);
      setOverview(ov);
      setTrends(tr);
      setProviders(pr);
      setRecentTx(txPage.items);
      setAuditLogs(logs);
      setOnline(true);
      setRefreshKey((k) => k + 1);
    } catch {
      setOnline(false);
    }
  }, []);

  useEffect(() => {
    refreshAll();
    const timer = setInterval(refreshAll, 12000);
    return () => clearInterval(timer);
  }, [refreshAll]);

  const handleFireBurst = async () => {
    setBursting(true);
    try {
      const res = await api.fireBurst(10);
      notify(`Burst done: ${res.succeeded}/${res.totalSent} succeeded · ${res.failoversUsed} failover rescue(s)`, 'success');
      await refreshAll();
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Burst failed', 'error');
    } finally {
      setBursting(false);
    }
  };

  const handleRecover = async (id: string, preferredProvider?: string) => {
    setDrawerBusy(true);
    try {
      const updated = await api.recoverPayment(id, preferredProvider);
      setSelectedTx(updated);
      notify(`Recovery status: ${updated.status}`, updated.status === 'RECOVERED' || updated.status === 'SUCCEEDED' ? 'success' : 'error');
      await refreshAll();
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Recovery failed', 'error');
    } finally {
      setDrawerBusy(false);
    }
  };

  const handleCancel = async (id: string) => {
    setDrawerBusy(true);
    try {
      const updated = await api.cancelPayment(id);
      setSelectedTx(updated);
      notify(`Transaction ${updated.orderReference} cancelled.`, 'info');
      await refreshAll();
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Cancel failed', 'error');
    } finally {
      setDrawerBusy(false);
    }
  };

  const navItems: { id: PageId; label: string; icon: React.ReactNode; badge?: number }[] = [
    { id: 'overview', label: 'Overview', icon: <LayoutDashboard size={16} /> },
    { id: 'transactions', label: 'Transactions', icon: <ListChecks size={16} /> },
    { id: 'providers', label: 'Providers & Chaos', icon: <Cpu size={16} />, badge: overview?.openCircuits || undefined },
    { id: 'routing', label: 'Routing Engine', icon: <Waypoints size={16} /> },
    { id: 'recovery', label: 'Recovery Queue', icon: <RefreshCw size={16} />, badge: (overview?.pendingRecoveryJobs ?? 0) + (overview?.deadLetterJobs ?? 0) || undefined },
    { id: 'analytics', label: 'Analytics & Audit', icon: <BarChart3 size={16} /> },
    { id: 'playground', label: 'API Playground', icon: <Terminal size={16} /> }
  ];

  const pageLabel = navItems.find((n) => n.id === page)?.label ?? 'Overview';

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-mark">
            <Layers size={18} strokeWidth={2.4} />
          </div>
          <div className="brand-text">
            <span className="brand-name">RelayPay</span>
            <span className="brand-sub">India · INR · v1.0</span>
          </div>
        </div>

        <div className="nav-section-label">Control Plane</div>
        <nav className="nav-list">
          {navItems.slice(0, 5).map((item) => (
            <button
              key={item.id}
              className={`nav-item ${page === item.id ? 'active' : ''}`}
              onClick={() => setPage(item.id)}
            >
              <span className="nav-item-left">{item.icon} {item.label}</span>
              {item.badge ? <span className="nav-pill tabular">{item.badge}</span> : null}
            </button>
          ))}
        </nav>

        <div className="nav-section-label" style={{ marginTop: 12 }}>Observability & Tools</div>
        <nav className="nav-list">
          {navItems.slice(5).map((item) => (
            <button
              key={item.id}
              className={`nav-item ${page === item.id ? 'active' : ''}`}
              onClick={() => setPage(item.id)}
            >
              <span className="nav-item-left">{item.icon} {item.label}</span>
            </button>
          ))}
        </nav>

        <div className="sidebar-footer">
          <div className="sim-notice">
            <strong><ShieldCheck size={13} color="var(--recovered)" /> INR Sandbox Simulation</strong>
            All 3 adapters (NovaPay, Veltrix, Kinetix) are simulated for INR payments. No real funds are processed.
          </div>
        </div>
      </aside>

      <div className="main-area">
        <header className="topbar">
          <div className="topbar-title-group">
            <span className="topbar-title">{pageLabel}</span>
            <span className="engine-status-pill" style={!online ? { background: 'var(--danger-soft)', color: 'var(--danger)', borderColor: 'var(--danger-border)' } : undefined}>
              <span className={`status-dot ${online ? 'green' : 'red'}`} />
              {online ? `${overview?.healthyProviders ?? 0}/${overview?.totalProviders ?? 3} Providers Healthy` : 'API Offline'}
            </span>
          </div>

          <div className="topbar-actions">
            <button className="btn btn-secondary btn-sm" onClick={refreshAll} title="Sync live state">
              <RefreshCw size={13} /> Sync
            </button>
            <button className="btn btn-primary btn-sm" onClick={() => setNewPaymentOpen(true)}>
              <Plus size={14} /> New Payment
            </button>
          </div>
        </header>

        <main className="page-content">
          {page === 'overview' && (
            <OverviewPage
              overview={overview}
              trends={trends}
              providers={providers}
              recentTx={recentTx}
              auditLogs={auditLogs}
              onSelectTx={setSelectedTx}
              onNavigate={(p) => setPage(p as PageId)}
              onFireBurst={handleFireBurst}
              bursting={bursting}
            />
          )}
          {page === 'transactions' && (
            <TransactionsPage
              refreshKey={refreshKey}
              onSelectTx={setSelectedTx}
              onNewPayment={() => setNewPaymentOpen(true)}
            />
          )}
          {page === 'providers' && (
            <ProvidersPage
              providers={providers}
              onRefresh={refreshAll}
              onNotify={notify}
              onFireBurst={handleFireBurst}
            />
          )}
          {page === 'routing' && (
            <RoutingEnginePage onNotify={notify} />
          )}
          {page === 'recovery' && (
            <RecoveryQueuePage refreshKey={refreshKey} onRefresh={refreshAll} onNotify={notify} />
          )}
          {page === 'analytics' && (
            <AnalyticsPage overview={overview} trends={trends} auditLogs={auditLogs} />
          )}
          {page === 'playground' && (
            <ApiPlaygroundPage onRefresh={refreshAll} onNotify={notify} />
          )}
        </main>
      </div>

      <TransactionDrawer
        tx={selectedTx}
        onClose={() => setSelectedTx(null)}
        onRecover={handleRecover}
        onCancel={handleCancel}
        busy={drawerBusy}
      />

      <NewPaymentModal
        open={newPaymentOpen}
        onClose={() => setNewPaymentOpen(false)}
        onCreated={(tx, replay) => {
          notify(
            replay
              ? `Idempotent replay: ${tx.orderReference} (${tx.status})`
              : `Payment ${tx.orderReference}: ${tx.status}${tx.failoverUsed ? ' (via failover)' : ''}`,
            tx.status === 'FAILED' ? 'error' : 'success'
          );
          setSelectedTx(tx);
          refreshAll();
        }}
        onError={(msg) => notify(msg, 'error')}
      />

      <div className="toast-container" aria-live="polite">
        {toasts.map((t) => (
          <div key={t.id} className={`toast ${t.type}`}>{t.msg}</div>
        ))}
      </div>
    </div>
  );
}

export default App;
