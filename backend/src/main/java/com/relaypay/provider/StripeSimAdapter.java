package com.relaypay.provider;

import org.springframework.stereotype.Component;

@Component
public class StripeSimAdapter extends AbstractSimulatedProviderAdapter {
    public StripeSimAdapter() {
        super("NOVA_PAY", "NovaPay Gateway (Sim)", "StripeSimAdapter", "nvp", 125, 45, 0.02);
    }
}
