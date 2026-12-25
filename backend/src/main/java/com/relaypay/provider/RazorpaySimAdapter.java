package com.relaypay.provider;

import org.springframework.stereotype.Component;

@Component
public class RazorpaySimAdapter extends AbstractSimulatedProviderAdapter {
    public RazorpaySimAdapter() {
        super("KINETIX", "Kinetix Pay (Sim)", "RazorpaySimAdapter", "knx", 195, 70, 0.045);
    }
}
