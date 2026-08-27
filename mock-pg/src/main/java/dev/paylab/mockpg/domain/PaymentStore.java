package dev.paylab.mockpg.domain;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

// 모든 상태 변경은 paymentKey 단위 compute 안에서 일어난다.
// 동시 confirm·동시 cancel 이 겹쳐도 키 하나에 대해서는 직렬화된다는 것이
// 이 목 서버가 스스로 지켜야 하는 성질이다 (B2·B5 테스트의 기반).
@Component
public class PaymentStore {

    private final ConcurrentHashMap<String, Payment> byPaymentKey = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> paymentKeyByOrderId = new ConcurrentHashMap<>();
    private final Clock clock;

    public PaymentStore(Clock clock) {
        this.clock = clock;
    }

    public Payment confirm(String paymentKey, String orderId, long amount) {
        var created = new Payment[1];
        byPaymentKey.compute(paymentKey, (key, existing) -> {
            if (existing != null) {
                throw new PgException(PgErrorCode.ALREADY_PROCESSED_PAYMENT);
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            created[0] = new Payment(
                    "2022-11-16", key, orderId, "mock-pg order", "tosspayments", "KRW", "카드",
                    amount, amount, PaymentStatus.DONE, now, now, newTransactionKey(), List.of());
            return created[0];
        });
        paymentKeyByOrderId.put(orderId, paymentKey);
        return created[0];
    }

    public Payment cancel(String paymentKey, String cancelReason, Long cancelAmount) {
        return byPaymentKey.compute(paymentKey, (key, existing) -> {
            if (existing == null) {
                throw new PgException(PgErrorCode.NOT_FOUND_PAYMENT);
            }
            if (existing.status() == PaymentStatus.CANCELED) {
                throw new PgException(PgErrorCode.NOT_CANCELABLE_AMOUNT);
            }
            long amount = cancelAmount == null ? existing.balanceAmount() : cancelAmount;
            if (amount <= 0 || amount > existing.balanceAmount()) {
                throw new PgException(PgErrorCode.NOT_CANCELABLE_AMOUNT);
            }
            return existing.cancel(new Cancel(
                    newTransactionKey(), cancelReason, amount, OffsetDateTime.now(clock), "DONE"));
        });
    }

    public Optional<Payment> findByPaymentKey(String paymentKey) {
        return Optional.ofNullable(byPaymentKey.get(paymentKey));
    }

    public Optional<Payment> findByOrderId(String orderId) {
        return Optional.ofNullable(paymentKeyByOrderId.get(orderId)).map(byPaymentKey::get);
    }

    public void clear() {
        byPaymentKey.clear();
        paymentKeyByOrderId.clear();
    }

    private String newTransactionKey() {
        return UUID.randomUUID().toString().replace("-", "").toUpperCase();
    }
}
