package dev.paylab.mockpg.toss.repository;

import dev.paylab.mockpg.toss.domain.Payment;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import org.springframework.stereotype.Repository;

// 저장과 원자성만 책임진다. 규칙(중복 승인·취소 한도)은 서비스가 compute 람다로 넘긴다.
// paymentKey 단위 compute 직렬화가 이 목 서버의 동시성 보장 지점이다.
@Repository
public class TossPaymentRepository {

    private final ConcurrentHashMap<String, Payment> byPaymentKey = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> paymentKeyByOrderId = new ConcurrentHashMap<>();

    public Payment compute(String paymentKey, BiFunction<String, Payment, Payment> remapping) {
        Payment result = byPaymentKey.compute(paymentKey, remapping);
        if (result != null) {
            paymentKeyByOrderId.put(result.orderId(), paymentKey);
        }
        return result;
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
}
