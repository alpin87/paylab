package dev.paylab.mockpg.toss.repository;

import dev.paylab.mockpg.common.store.BoundedStore;
import dev.paylab.mockpg.toss.domain.IdempotencyRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

// 멱등 기록 저장소. 유효기간이 지난 기록은 없는 것으로 취급한다.
// 저장 키는 규격의 스코프 그대로 (멱등키 + API 키 + 주소 + 메서드) 4-튜플이다.
@Repository
public class TossIdempotencyRepository {

    private final BoundedStore<IdempotencyRecord> records;
    private final Duration ttl;
    private final Clock clock;

    public TossIdempotencyRepository(
            @Value("${mockpg.store.capacity:10000}") int capacity,
            @Value("${mockpg.toss.idempotency-ttl-days:15}") int ttlDays,
            Clock clock) {
        this.records = new BoundedStore<>(capacity);
        this.ttl = Duration.ofDays(ttlDays);
        this.clock = clock;
    }

    public static String scopeKey(String secretKey, String method, String path, String idempotencyKey) {
        return secretKey + '|' + method + '|' + path + '|' + idempotencyKey;
    }

    public Optional<IdempotencyRecord> find(String scopeKey) {
        return records.get(scopeKey).filter(this::isAlive);
    }

    public void save(String scopeKey, IdempotencyRecord record) {
        records.put(scopeKey, record);
    }

    public void remove(String scopeKey) {
        records.remove(scopeKey);
    }

    public void clear() {
        records.clear();
    }

    private boolean isAlive(IdempotencyRecord record) {
        return Duration.between(record.createdAt(), OffsetDateTime.now(clock)).compareTo(ttl) < 0;
    }
}
