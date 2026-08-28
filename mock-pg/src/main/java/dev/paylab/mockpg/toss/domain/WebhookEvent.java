package dev.paylab.mockpg.toss.domain;

// 토스 웹훅 페이로드: eventType + createdAt(마이크로초 6자리, 오프셋 없음) + data=Payment 객체.
// 결제 웹훅에는 서명 필드·헤더가 없다 — 규격 근거는 toss/GUIDE.md
public record WebhookEvent(String eventType, String createdAt, Payment data) {
}
