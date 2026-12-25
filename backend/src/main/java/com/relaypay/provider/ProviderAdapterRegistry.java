package com.relaypay.provider;

import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class ProviderAdapterRegistry {
    private final Map<String, PaymentProviderAdapter> adapters = new LinkedHashMap<>();

    public ProviderAdapterRegistry(List<PaymentProviderAdapter> adapterList) {
        for (PaymentProviderAdapter adapter : adapterList) {
            adapters.put(adapter.getProviderCode(), adapter);
        }
    }

    public Optional<PaymentProviderAdapter> getAdapter(String code) {
        return Optional.ofNullable(adapters.get(code));
    }

    public Collection<PaymentProviderAdapter> getAllAdapters() {
        return Collections.unmodifiableCollection(adapters.values());
    }
}
