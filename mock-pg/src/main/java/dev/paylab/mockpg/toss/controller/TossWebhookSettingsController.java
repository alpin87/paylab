package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.toss.domain.WebhookSettings;
import dev.paylab.mockpg.toss.dto.WebhookSettingsRequest;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.error.TossException;
import dev.paylab.mockpg.toss.service.TossWebhookDispatcher;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 목 전용 컨트롤 엔드포인트 — 실제 토스 경로(/v1/*)와 겹치지 않는 /mock 네임스페이스.
// A3 장애 주입도 이 네임스페이스를 재사용한다.
@RestController
public class TossWebhookSettingsController {

    private final TossWebhookDispatcher dispatcher;

    public TossWebhookSettingsController(TossWebhookDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @PostMapping("/mock/toss/webhook-settings")
    public WebhookSettings configure(@RequestBody WebhookSettingsRequest request) {
        if (request.targetUrl() == null || request.targetUrl().isBlank() || request.scenario() == null) {
            throw new TossException(TossErrorCode.INVALID_REQUEST);
        }
        // 여기서 거르지 않으면 잘못된 URL 이 설정 시점의 400 이 아니라
        // 승인 시점의 발송 스레드 예외로 나타난다.
        try {
            java.net.URI.create(request.targetUrl());
        } catch (IllegalArgumentException e) {
            throw new TossException(TossErrorCode.INVALID_REQUEST);
        }
        WebhookSettings settings = new WebhookSettings(
                request.targetUrl(), request.scenario(),
                request.delayMillis() == null ? 0 : request.delayMillis());
        dispatcher.configure(settings);
        return settings;
    }

    @DeleteMapping("/mock/toss/webhook-settings")
    public void reset() {
        dispatcher.reset();
    }
}
