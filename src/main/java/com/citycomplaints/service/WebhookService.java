package com.citycomplaints.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

/**
 * Fire-and-forget webhook delivery — mirrors Python's app/services/webhook.py.
 *
 * @Async ensures the method runs on a separate virtual thread so the HTTP
 * response is returned to the citizen before the webhook completes.
 * All errors are logged and swallowed — webhook delivery is best-effort.
 */
@Service
public class WebhookService {

    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);

    private final RestTemplate restTemplate;

    public WebhookService() {
        this.restTemplate = new RestTemplate();
    }

    /**
     * POST a complaint.grouped event payload to the tenant's webhook URL.
     * Runs asynchronously (fire-and-forget) via @Async + virtual thread executor.
     */
    @Async
    public CompletableFuture<Void> dispatchGroupingWebhook(
            String webhookUrl,
            UUID complaintId,
            GroupingResult result,
            int timeoutSeconds) {

        Map<String, Object> payload = new HashMap<>();
        payload.put("event", "complaint.grouped");
        payload.put("complaint_id", complaintId.toString());
        payload.put("group_id", result.groupId() != null ? result.groupId().toString() : null);
        payload.put("status", result.status());
        payload.put("similarity_score", result.similarityScore());
        payload.put("timestamp", Instant.now().toString());

        log.info("webhook_dispatching url={} event=complaint.grouped", webhookUrl);
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

            var response = restTemplate.postForEntity(webhookUrl, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("webhook_delivered url={} status={}", webhookUrl, response.getStatusCode().value());
            } else {
                log.warn("webhook_non_2xx url={} status={}", webhookUrl, response.getStatusCode().value());
            }
        } catch (Exception e) {
            log.error("webhook_dispatch_failed url={} error={}", webhookUrl, e.getMessage());
        }

        return CompletableFuture.completedFuture(null);
    }

    public record GroupingResult(UUID groupId, String status, Double similarityScore) {}
}
