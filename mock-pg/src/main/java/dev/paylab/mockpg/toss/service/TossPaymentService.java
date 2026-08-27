package dev.paylab.mockpg.toss.service;

import dev.paylab.mockpg.toss.domain.Cancel;
import dev.paylab.mockpg.toss.domain.Payment;
import dev.paylab.mockpg.toss.domain.PaymentStatus;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.error.TossException;
import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TossPaymentService {

    private final TossPaymentRepository repository;
    private final Clock clock;

    public TossPaymentService(TossPaymentRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public Payment confirm(String paymentKey, String orderId, long amount) {
        return repository.compute(paymentKey, (key, existing) -> {
            if (existing != null) {
                throw new TossException(TossErrorCode.ALREADY_PROCESSED_PAYMENT);
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            return new Payment(
                    "2022-11-16", key, orderId, "mock-pg order", "tosspayments", "KRW", "카드",
                    amount, amount, PaymentStatus.DONE, now, now, newTransactionKey(), List.of());
        });
    }

    public Payment cancel(String paymentKey, String cancelReason, Long cancelAmount) {
        return repository.compute(paymentKey, (key, existing) -> {
            if (existing == null) {
                throw new TossException(TossErrorCode.NOT_FOUND_PAYMENT);
            }
            if (existing.status() == PaymentStatus.CANCELED) {
                throw new TossException(TossErrorCode.NOT_CANCELABLE_AMOUNT);
            }
            long amount = cancelAmount == null ? existing.balanceAmount() : cancelAmount;
            if (amount <= 0 || amount > existing.balanceAmount()) {
                throw new TossException(TossErrorCode.NOT_CANCELABLE_AMOUNT);
            }
            return existing.cancel(new Cancel(
                    newTransactionKey(), cancelReason, amount, OffsetDateTime.now(clock), "DONE"));
        });
    }

    public Payment findByPaymentKey(String paymentKey) {
        return repository.findByPaymentKey(paymentKey)
                .orElseThrow(() -> new TossException(TossErrorCode.NOT_FOUND_PAYMENT));
    }

    public Payment findByOrderId(String orderId) {
        return repository.findByOrderId(orderId)
                .orElseThrow(() -> new TossException(TossErrorCode.NOT_FOUND_PAYMENT));
    }

    private String newTransactionKey() {
        return UUID.randomUUID().toString().replace("-", "").toUpperCase();
    }
}
