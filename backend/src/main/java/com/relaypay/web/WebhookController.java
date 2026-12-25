package com.relaypay.web;

import com.relaypay.service.WebhookEventService;
import com.relaypay.service.WebhookEventService.WebhookEvent;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {
    private final WebhookEventService webhookService;

    public WebhookController(WebhookEventService webhookService) {
        this.webhookService = webhookService;
    }

    @GetMapping("/events")
    public List<WebhookEvent> listEvents(@RequestParam(defaultValue = "25") int limit) {
        return webhookService.listRecent(limit);
    }

    @PostMapping("/verify")
    public Map<String, Object> verify(@RequestBody Map<String, String> req) {
        String payload = req.get("payload");
        String signature = req.get("signature");
        return Map.of("valid", webhookService.verifySignature(payload, signature));
    }
}
