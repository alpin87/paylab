package dev.paylab.mockpg.toss.service;

import dev.paylab.mockpg.common.concurrent.KeyedLock;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// 승인·취소 규칙을 담당한다. 같은 paymentKey 의 읽기-검증-쓰기는 KeyedLock 으로 직렬화한다 —
// 락 없이 하면 두 요청이 같은 잔액을 읽고 각자 취소해 합계가 원금을 넘는다.
@Service
public class TossPaymentService {

    private static final Logger log = LoggerFactory.getLogger("flow");

    private final TossPaymentRepository repository;
    private final KeyedLock lock;
    private final Clock clock;

    public TossPaymentService(TossPaymentRepository repository, KeyedLock lock, Clock clock) {
        this.repository = repository;
        this.lock = lock;
        this.clock = clock;
    }

    public Payment confirm(String paymentKey, String orderId, long amount) {
        lock.lock(paymentKey);
        try {
            if (repository.findByPaymentKey(paymentKey).isPresent()) {
                throw new TossException(TossErrorCode.ALREADY_PROCESSED_PAYMENT);
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            Payment payment = new Payment(
                    "2022-11-16", paymentKey, orderId, "mock-pg order", "tosspayments", "KRW", "카드",
                    amount, amount, PaymentStatus.DONE, now, now, newTransactionKey(), List.of());
            repository.save(payment);
            log.info("[toss ]   승인 paymentKey={} orderId={} amount={} → {}",
                    paymentKey, orderId, amount, payment.status());
            return payment;
        } finally {
            lock.unlock(paymentKey);
        }
    }

    public Payment cancel(String paymentKey, String cancelReason, Long cancelAmount) {
        lock.lock(paymentKey);
        try {
            Payment existing = repository.findByPaymentKey(paymentKey)
                    .orElseThrow(() -> new TossException(TossErrorCode.NOT_FOUND_PAYMENT));
            // 이미 취소된 결제의 재취소는 금액이 아니라 결제 상태의 문제다.
            // 토스 문서가 상충하는 지점 — FAQ 는 NOT_CANCELABLE_PAYMENT, 에러 표에는
            // ALREADY_CANCELED_PAYMENT(400)도 있다. 발생 조건이 서술된 쪽을 따랐다 (toss/GUIDE.md).
            if (existing.status() == PaymentStatus.CANCELED) {
                throw new TossException(TossErrorCode.NOT_CANCELABLE_PAYMENT);
            }
            long amount = cancelAmount == null ? existing.balanceAmount() : cancelAmount;
            if (amount <= 0 || amount > existing.balanceAmount()) {
                throw new TossException(TossErrorCode.NOT_CANCELABLE_AMOUNT);
            }
            Payment canceled = existing.cancel(new Cancel(
                    newTransactionKey(), cancelReason, amount, OffsetDateTime.now(clock), "DONE"));
            repository.save(canceled);
            log.info("[toss ]   취소 paymentKey={} amount={} → {} (잔액 {})",
                    paymentKey, amount, canceled.status(), canceled.balanceAmount());
            return canceled;
        } finally {
            lock.unlock(paymentKey);
        }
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
