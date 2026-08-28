package dev.paylab.mockpg.toss.domain;

import java.time.OffsetDateTime;

// 멱등 요청 한 건의 기록. 처리 중이면 응답이 아직 없고, 끝나면 응답 전문을 담는다.
public record IdempotencyRecord(
        State state,
        int httpStatus,
        String contentType,
        String body,
        OffsetDateTime createdAt
) {

    public enum State {
        IN_PROGRESS, COMPLETED
    }

    public static IdempotencyRecord inProgress(OffsetDateTime at) {
        return new IdempotencyRecord(State.IN_PROGRESS, 0, null, null, at);
    }

    public IdempotencyRecord completed(int httpStatus, String contentType, String body) {
        return new IdempotencyRecord(State.COMPLETED, httpStatus, contentType, body, createdAt);
    }
}
