package com.relaypay.web;

import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.RoutingRule;
import com.relaypay.repository.PaymentProviderRepository;
import com.relaypay.routing.AdaptiveRoutingEngine;
import com.relaypay.routing.ProviderScore;
import com.relaypay.service.RoutingRuleService;
import com.relaypay.util.CurrencyUtils;
import com.relaypay.web.dto.ProviderDtos.SimulateRoutingRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/routing")
public class RoutingController {
    private final RoutingRuleService routingRuleService;
    private final PaymentProviderRepository providerRepo;
    private final AdaptiveRoutingEngine routingEngine;

    public RoutingController(
            RoutingRuleService routingRuleService,
            PaymentProviderRepository providerRepo,
            AdaptiveRoutingEngine routingEngine) {
        this.routingRuleService = routingRuleService;
        this.providerRepo = providerRepo;
        this.routingEngine = routingEngine;
    }

    @GetMapping("/config")
    public RoutingRule getConfig() {
        return routingRuleService.getActiveRule();
    }

    @PutMapping("/config")
    public RoutingRule updateConfig(@RequestBody RoutingRule rule) {
        return routingRuleService.updateActiveRule(rule);
    }

    @PostMapping("/simulate")
    public List<ProviderScore> simulate(@RequestBody SimulateRoutingRequest req) {
        RoutingRule rule = routingRuleService.getActiveRule();
        List<PaymentProvider> providers = providerRepo.findAllByOrderByPriorityOrderAsc();
        long amount = req.amountCents() > 0 ? req.amountCents() : 199900;
        String currency = CurrencyUtils.validateAndNormalizeCurrency(req.currency());
        return routingEngine.scoreAndRank(providers, rule, amount, currency, req.strategy(), req.preferredProviderCode());
    }
}
