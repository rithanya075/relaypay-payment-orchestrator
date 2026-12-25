package com.relaypay.provider;

public interface PaymentProviderAdapter {
    String getProviderCode();
    String getDisplayName();
    String getAdapterType();
    ProviderResponse charge(ProviderRequest request);
    ProviderHealthResponse checkHealth();
    ProviderChaosConfig getChaosConfig();
    void updateChaosConfig(ProviderChaosConfig config);
}
