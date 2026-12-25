package com.relaypay.web;

import com.relaypay.repository.PaymentProviderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {
    private final PaymentProviderRepository providerRepo;
    private final boolean redisEnabled;
    private final String activeProfile;
    private final String defaultCurrency;
    private final String defaultLocale;

    public HealthController(
            PaymentProviderRepository providerRepo,
            @Value("${relaypay.redis.enabled:false}") boolean redisEnabled,
            @Value("${spring.profiles.active:local}") String activeProfile,
            @Value("${relaypay.currency.default:INR}") String defaultCurrency,
            @Value("${relaypay.currency.locale:en-IN}") String defaultLocale) {
        this.providerRepo = providerRepo;
        this.redisEnabled = redisEnabled;
        this.activeProfile = activeProfile;
        this.defaultCurrency = defaultCurrency;
        this.defaultLocale = defaultLocale;
    }

    @GetMapping
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "RelayPay Orchestrator",
                "profile", activeProfile,
                "defaultCurrency", defaultCurrency,
                "locale", defaultLocale,
                "cacheBackend", redisEnabled ? "Redis 7" : "In-Memory Fallback",
                "providersRegistered", providerRepo.count(),
                "simulatedMode", true,
                "timestamp", Instant.now().toString()
        );
    }
}
