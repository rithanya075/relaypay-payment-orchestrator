package com.relaypay.provider;

import org.springframework.stereotype.Component;

@Component
public class AdyenSimAdapter extends AbstractSimulatedProviderAdapter {
    public AdyenSimAdapter() {
        super("VELTRIX", "Veltrix Payments (Sim)", "AdyenSimAdapter", "vlx", 165, 60, 0.035);
    }
}
