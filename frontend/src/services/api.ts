import type {
  AuditLog,
  ErrorBreakdown,
  OverviewMetrics,
  PagedResponse,
  PaymentProvider,
  PaymentTransaction,
  ProviderChaosConfig,
  ProviderHealthMetric,
  ProviderScore,
  RecoveryJob,
  RoutingRule,
  RoutingStrategy,
  TrendPoint
} from '../types';

const RAW_API_BASE = (import.meta.env.VITE_API_BASE as string | undefined)?.trim();
const API_BASE = RAW_API_BASE ? RAW_API_BASE.replace(/\/+$/, '') : '/api/v1';

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {})
    }
  });
  if (!res.ok) {
    let errMsg = `HTTP ${res.status}`;
    try {
      const body = await res.json();
      errMsg = body.message || body.error || errMsg;
    } catch {
      // ignore
    }
    throw new Error(errMsg);
  }
  return res.json() as Promise<T>;
}

export interface CreatePaymentPayload {
  amountCents: number;
  currency: string;
  paymentMethod: string;
  orderReference?: string;
  idempotencyKey?: string;
  customerEmail?: string;
  description?: string;
  preferredProviderCode?: string;
  routingStrategy?: RoutingStrategy;
  simulateDecline?: boolean;
}

export const api = {
  getHealth: () => request<Record<string, unknown>>('/health'),

  getOverview: (hours = 24) => request<OverviewMetrics>(`/analytics/overview?hours=${hours}`),
  getTrends: (hours = 24) => request<TrendPoint[]>(`/analytics/trends?hours=${hours}`),
  getErrors: () => request<ErrorBreakdown[]>('/analytics/errors'),
  getAuditLogs: (limit = 40) => request<AuditLog[]>(`/analytics/audit-logs?limit=${limit}`),

  listPayments: (params: {
    status?: string;
    provider?: string;
    currency?: string;
    failoverOnly?: boolean;
    search?: string;
    page?: number;
    size?: number;
  } = {}) => {
    const qs = new URLSearchParams();
    if (params.status) qs.set('status', params.status);
    if (params.provider) qs.set('provider', params.provider);
    if (params.currency) qs.set('currency', params.currency);
    if (params.failoverOnly) qs.set('failoverOnly', 'true');
    if (params.search) qs.set('search', params.search);
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(params.size ?? 20));
    return request<PagedResponse<PaymentTransaction>>(`/payments?${qs.toString()}`);
  },

  getPayment: (id: string) => request<PaymentTransaction>(`/payments/${id}`),

  createPaymentRaw: async (payload: CreatePaymentPayload, idempotencyKey?: string) => {
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };
    if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
    const res = await fetch(`${API_BASE}/payments`, {
      method: 'POST',
      headers,
      body: JSON.stringify(payload)
    });
    const body = await res.json();
    return {
      status: res.status,
      ok: res.ok,
      replayHeader: res.headers.get('X-Idempotent-Replay'),
      correlationId: res.headers.get('X-Correlation-Id'),
      body
    };
  },

  recoverPayment: (id: string, preferredProvider?: string) =>
    request<PaymentTransaction>(`/payments/${id}/recover`, {
      method: 'POST',
      body: JSON.stringify({ preferredProvider: preferredProvider || null })
    }),

  cancelPayment: (id: string) =>
    request<PaymentTransaction>(`/payments/${id}/cancel`, { method: 'POST' }),

  listProviders: () => request<PaymentProvider[]>('/providers'),
  getProviderMetrics: (code: string, limit = 16) =>
    request<ProviderHealthMetric[]>(`/providers/${code}/metrics?limit=${limit}`),
  triggerHealthCheck: (code: string) =>
    request<{ providerCode: string; status: string; latencyMs: number; message: string }>(
      `/providers/${code}/health-check`,
      { method: 'POST' }
    ),
  updateProvider: (code: string, body: { enabled?: boolean; priorityOrder?: number }) =>
    request<PaymentProvider>(`/providers/${code}`, {
      method: 'PATCH',
      body: JSON.stringify(body)
    }),
  controlCircuit: (code: string, action: 'OPEN' | 'HALF_OPEN' | 'CLOSE' | 'RESET') =>
    request<PaymentProvider>(`/providers/${code}/circuit`, {
      method: 'POST',
      body: JSON.stringify({ action })
    }),
  updateChaos: (code: string, config: ProviderChaosConfig) =>
    request<PaymentProvider>(`/providers/${code}/chaos`, {
      method: 'PUT',
      body: JSON.stringify(config)
    }),

  getRoutingConfig: () => request<RoutingRule>('/routing/config'),
  updateRoutingConfig: (rule: Partial<RoutingRule>) =>
    request<RoutingRule>('/routing/config', {
      method: 'PUT',
      body: JSON.stringify(rule)
    }),
  simulateRouting: (payload: {
    amountCents: number;
    currency: string;
    strategy?: RoutingStrategy;
    preferredProviderCode?: string;
  }) =>
    request<ProviderScore[]>('/routing/simulate', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),

  listRecoveryJobs: (status?: string) =>
    request<RecoveryJob[]>(`/recovery/jobs${status ? `?status=${status}` : ''}`),
  retryRecoveryJob: (id: string, preferredProvider?: string) =>
    request<PaymentTransaction>(`/recovery/jobs/${id}/retry`, {
      method: 'POST',
      body: JSON.stringify({ preferredProvider: preferredProvider || null })
    }),
  processDueRecoveries: () =>
    request<{ processedCount: number; timestamp: string }>('/recovery/process-due', { method: 'POST' }),

  fireBurst: (count = 10, currency = DEFAULT_CURRENCY) =>
    request<{
      totalSent: number;
      succeeded: number;
      failoversUsed: number;
      recovering: number;
      failed: number;
    }>('/simulator/burst', {
      method: 'POST',
      body: JSON.stringify({ count, currency: currency || DEFAULT_CURRENCY, minAmountCents: 49900, maxAmountCents: 4999900 })
    })
};

export const DEFAULT_CURRENCY = 'INR';
export const DEFAULT_LOCALE = 'en-IN';

export function formatMoney(paise: number, currency = DEFAULT_CURRENCY): string {
  const safeCurrency = (currency || DEFAULT_CURRENCY).toUpperCase();
  const isWhole = paise % 100 === 0;
  try {
    return new Intl.NumberFormat(DEFAULT_LOCALE, {
      style: 'currency',
      currency: safeCurrency,
      minimumFractionDigits: isWhole ? 0 : 2,
      maximumFractionDigits: 2
    }).format(paise / 100);
  } catch {
    return `₹${(paise / 100).toLocaleString(DEFAULT_LOCALE, {
      minimumFractionDigits: isWhole ? 0 : 2,
      maximumFractionDigits: 2
    })}`;
  }
}

export function formatNumber(value: number): string {
  return new Intl.NumberFormat(DEFAULT_LOCALE).format(value);
}

export function formatShortTime(iso: string): string {
  try {
    const d = new Date(iso);
    return d.toLocaleTimeString(DEFAULT_LOCALE, { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  } catch {
    return iso;
  }
}

export function formatRelative(iso: string): string {
  try {
    const diff = Math.round((Date.now() - new Date(iso).getTime()) / 1000);
    if (diff < 5) return 'just now';
    if (diff < 60) return `${diff}s ago`;
    if (diff < 3600) return `${Math.floor(diff / 60)}m ago`;
    if (diff < 86400) return `${Math.floor(diff / 3600)}h ago`;
    return `${Math.floor(diff / 86400)}d ago`;
  } catch {
    return iso;
  }
}

export function providerColor(code: string | null | undefined): string {
  if (code === 'NOVA_PAY') return '#1d4ed8';
  if (code === 'VELTRIX') return '#0f766e';
  if (code === 'KINETIX') return '#d97706';
  return '#64748b';
}

export function providerLabel(code: string | null | undefined): string {
  if (code === 'NOVA_PAY') return 'NovaPay';
  if (code === 'VELTRIX') return 'Veltrix';
  if (code === 'KINETIX') return 'Kinetix';
  return code || '—';
}
