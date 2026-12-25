export type PaymentStatus =
  | 'PENDING'
  | 'PROCESSING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'RECOVERING'
  | 'RECOVERED'
  | 'CANCELLED';

export type CircuitState = 'CLOSED' | 'OPEN' | 'HALF_OPEN';
export type HealthStatus = 'HEALTHY' | 'DEGRADED' | 'DOWN';
export type AttemptStatus = 'SUCCEEDED' | 'FAILED' | 'TIMEOUT' | 'SKIPPED_CIRCUIT_OPEN';
export type RecoveryStatus = 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'DEAD_LETTER';
export type RoutingStrategy = 'ADAPTIVE' | 'PRIORITY' | 'LOWEST_LATENCY' | 'LOWEST_COST' | 'ROUND_ROBIN';

export interface PaymentAttempt {
  id: string;
  attemptNumber: number;
  providerCode: string;
  status: AttemptStatus;
  errorCode: string | null;
  errorMessage: string | null;
  retryable: boolean;
  latencyMs: number;
  backoffDelayMs: number;
  routingScore: number;
  routingReason: string | null;
  providerReference: string | null;
  attemptedAt: string;
}

export interface PaymentTransaction {
  id: string;
  orderReference: string;
  idempotencyKey: string;
  amountCents: number;
  currency: string;
  status: PaymentStatus;
  paymentMethod: string;
  customerEmailMasked: string;
  description: string;
  selectedProviderCode: string | null;
  preferredProviderCode: string | null;
  providerReference: string | null;
  routingStrategy: RoutingStrategy;
  failoverUsed: boolean;
  attemptCount: number;
  processingTimeMs: number;
  failureCode: string | null;
  failureMessage: string | null;
  correlationId: string | null;
  createdAt: string;
  updatedAt: string;
  attempts: PaymentAttempt[];
}

export interface PagedResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ProviderChaosConfig {
  forceOutage: boolean;
  failureRate: number;
  timeoutRate: number;
  extraLatencyMs: number;
  simulateSlowProbe: boolean;
}

export interface PaymentProvider {
  id: string;
  code: string;
  displayName: string;
  adapterType: string;
  region: string;
  enabled: boolean;
  priorityOrder: number;
  feePercentage: number;
  fixedFeeCents: number;
  supportedCurrencies: string;
  circuitState: CircuitState;
  healthStatus: HealthStatus;
  consecutiveFailures: number;
  consecutiveSuccesses: number;
  totalRequests: number;
  totalSuccesses: number;
  totalFailures: number;
  ewmaLatencyMs: number;
  rollingSuccessRate: number;
  circuitOpenedAt: string | null;
  lastHealthCheckAt: string | null;
  chaos: ProviderChaosConfig;
}

export interface ProviderHealthMetric {
  id: string;
  providerCode: string;
  healthStatus: HealthStatus;
  circuitState: CircuitState;
  successRate: number;
  avgLatencyMs: number;
  p95LatencyMs: number;
  sampleCount: number;
  errorCount: number;
  recordedAt: string;
}

export interface RoutingRule {
  id: string;
  name: string;
  strategy: RoutingStrategy;
  weightSuccessRate: number;
  weightLatency: number;
  weightHealth: number;
  weightCost: number;
  weightAffinity: number;
  maxRetries: number;
  baseBackoffMs: number;
  maxBackoffMs: number;
  cbFailureThreshold: number;
  cbOpenDurationSec: number;
  cbHalfOpenProbes: number;
  active: boolean;
  updatedAt: string;
}

export interface ProviderScore {
  providerCode: string;
  displayName: string;
  eligible: boolean;
  exclusionReason: string | null;
  totalScore: number;
  successRateScore: number;
  latencyScore: number;
  healthScore: number;
  costScore: number;
  affinityScore: number;
  rollingSuccessRate: number;
  ewmaLatencyMs: number;
  estimatedFeeCents: number;
  circuitState: CircuitState;
  healthStatus: HealthStatus;
  reason: string;
}

export interface RecoveryJob {
  id: string;
  transactionId: string;
  orderReference: string;
  amountCents: number;
  currency: string;
  status: RecoveryStatus;
  retryCount: number;
  maxRetries: number;
  lastProviderCode: string | null;
  lastErrorCode: string | null;
  nextRetryAt: string;
  resolutionNote: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ProviderShare {
  providerCode: string;
  displayName: string;
  transactionCount: number;
  percentage: number;
  ewmaLatencyMs: number;
  successRatePct: number;
}

export interface OverviewMetrics {
  totalTransactions: number;
  succeededCount: number;
  failedCount: number;
  recoveringCount: number;
  failoverSaves: number;
  totalVolumeCents: number;
  recoveredVolumeCents: number;
  successRatePct: number;
  avgLatencyMs: number;
  p50LatencyMs: number;
  p95LatencyMs: number;
  p99LatencyMs: number;
  totalProviders: number;
  healthyProviders: number;
  openCircuits: number;
  pendingRecoveryJobs: number;
  deadLetterJobs: number;
  providerDistribution: ProviderShare[];
}

export interface TrendPoint {
  label: string;
  total: number;
  succeeded: number;
  failed: number;
  failovers: number;
  volumeCents: number;
  successRatePct: number;
  avgLatencyMs: number;
}

export interface ErrorBreakdown {
  errorCode: string;
  count: number;
  retryable: boolean;
  avgLatencyMs: number;
}

export interface AuditLog {
  id: string;
  entityType: string;
  entityId: string;
  action: string;
  actor: string;
  details: string;
  correlationId: string | null;
  createdAt: string;
}
