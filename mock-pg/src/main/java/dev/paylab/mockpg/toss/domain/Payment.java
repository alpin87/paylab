package dev.paylab.mockpg.toss.domain;

import java.time.OffsetDateTime;
import java.util.List;

public record Payment(
        String version,
        String paymentKey,
        String orderId,
        String orderName,
        String mId,
        String currency,
        String method,
        long totalAmount,
        long balanceAmount,
        PaymentStatus status,
        OffsetDateTime requestedAt,
        OffsetDateTime approvedAt,
        String lastTransactionKey,
        List<Cancel> cancels
) {

    public Payment cancel(Cancel cancel) {
        long balance = balanceAmount - cancel.cancelAmount();
        var history = new java.util.ArrayList<>(cancels == null ? List.<Cancel>of() : cancels);
        history.add(cancel);
        return new Payment(version, paymentKey, orderId, orderName, mId, currency, method,
                totalAmount, balance,
                balance == 0 ? PaymentStatus.CANCELED : PaymentStatus.PARTIAL_CANCELED,
                requestedAt, approvedAt, cancel.transactionKey(), List.copyOf(history));
    }
}
