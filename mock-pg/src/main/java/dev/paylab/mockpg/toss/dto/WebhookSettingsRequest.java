package dev.paylab.mockpg.toss.dto;

import dev.paylab.mockpg.toss.domain.WebhookScenario;

public record WebhookSettingsRequest(String targetUrl, WebhookScenario scenario, Long delayMillis) {
}
