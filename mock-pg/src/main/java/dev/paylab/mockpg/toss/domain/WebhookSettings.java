package dev.paylab.mockpg.toss.domain;

public record WebhookSettings(String targetUrl, WebhookScenario scenario, long delayMillis) {
}
