package dev.paylab.mockpg.toss.domain;

import java.time.OffsetDateTime;

public record Cancel(
        String transactionKey,
        String cancelReason,
        long cancelAmount,
        OffsetDateTime canceledAt,
        String cancelStatus
) {
}
