package dev.paylab.mockpg.kakao.repository;

import dev.paylab.mockpg.common.store.BoundedStore;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

// toss 와 같은 규약: 저장과 조회만 담당하고, 규칙과 직렬화는 서비스가 KeyedLock 으로 처리한다.
@Repository
public class KakaoPaymentRepository {

    private final BoundedStore<KakaoPayment> byTid;

    public KakaoPaymentRepository(@Value("${mockpg.store.capacity:10000}") int capacity) {
        this.byTid = new BoundedStore<>(capacity);
    }

    public void save(KakaoPayment payment) {
        byTid.put(payment.tid(), payment);
    }

    public Optional<KakaoPayment> findByTid(String tid) {
        return byTid.get(tid);
    }

    public void clear() {
        byTid.clear();
    }
}
