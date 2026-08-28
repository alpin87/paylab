package dev.paylab.mockpg.toss.repository;

import dev.paylab.mockpg.common.store.BoundedStore;
import dev.paylab.mockpg.toss.domain.Payment;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

// 저장과 조회만 담당한다. 규칙과 직렬화는 서비스가 KeyedLock 으로 처리한다.
// 저장소는 상한이 있다 — 상시 구동 시 무한히 쌓여 힙을 채우는 것을 막는다.
@Repository
public class TossPaymentRepository {

    private final BoundedStore<Payment> byPaymentKey;
    private final BoundedStore<String> paymentKeyByOrderId;

    public TossPaymentRepository(@Value("${mockpg.store.capacity:10000}") int capacity) {
        this.byPaymentKey = new BoundedStore<>(capacity);
        this.paymentKeyByOrderId = new BoundedStore<>(capacity);
    }

    public void save(Payment payment) {
        byPaymentKey.put(payment.paymentKey(), payment);
        paymentKeyByOrderId.put(payment.orderId(), payment.paymentKey());
    }

    public Optional<Payment> findByPaymentKey(String paymentKey) {
        return byPaymentKey.get(paymentKey);
    }

    public Optional<Payment> findByOrderId(String orderId) {
        return paymentKeyByOrderId.get(orderId).flatMap(byPaymentKey::get);
    }

    public void clear() {
        byPaymentKey.clear();
        paymentKeyByOrderId.clear();
    }
}
