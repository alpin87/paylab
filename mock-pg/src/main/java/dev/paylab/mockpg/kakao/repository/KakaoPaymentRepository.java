package dev.paylab.mockpg.kakao.repository;

import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import org.springframework.stereotype.Repository;

// toss 와 같은 규약: 저장과 tid 단위 원자 연산만 담당하고 규칙은 서비스가 람다로 넘긴다.
@Repository
public class KakaoPaymentRepository {

    private final ConcurrentHashMap<String, KakaoPayment> byTid = new ConcurrentHashMap<>();

    public KakaoPayment compute(String tid, BiFunction<String, KakaoPayment, KakaoPayment> remapping) {
        return byTid.compute(tid, remapping);
    }

    public Optional<KakaoPayment> findByTid(String tid) {
        return Optional.ofNullable(byTid.get(tid));
    }

    public void clear() {
        byTid.clear();
    }
}
