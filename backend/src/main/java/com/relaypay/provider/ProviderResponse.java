package com.relaypay.provider;

public record ProviderResponse(
        boolean success,
        boolean timeout,
        boolean retryable,
        String providerReference,
        String errorCode,
        String errorMessage,
        long latencyMs
) {
    public static ProviderResponse succeeded(String ref, long latencyMs) {
        return new ProviderResponse(true, false, false, ref, null, null, latencyMs);
    }

    public static ProviderResponse transientFailure(String code, String message, boolean timeout, long latencyMs) {
        return new ProviderResponse(false, timeout, true, null, code, message, latencyMs);
    }

    public static ProviderResponse terminalDecline(String code, String message, long latencyMs) {
        return new ProviderResponse(false, false, false, null, code, message, latencyMs);
    }
}
