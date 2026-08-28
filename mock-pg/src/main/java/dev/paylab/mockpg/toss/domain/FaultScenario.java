package dev.paylab.mockpg.toss.domain;

// RESPONSE_DELAY 는 "응답 지연"과 "타임아웃 후 성공(응답 유실)" 두 증명에 함께 쓰인다 —
// 응답 유실은 서버 메커니즘이 아니라 지연 > 클라이언트 타임아웃으로 생기는 클라이언트 관점 현상이다.
public enum FaultScenario {
    RESPONSE_DELAY, SERVER_ERROR
}
