package dev.paylab.mockpg.common.store;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

// 용량 상한이 있는 저장소. 상한을 넘으면 가장 오래 손대지 않은 항목부터 버린다.
//
// 목 서버를 상시 구동(예: 나스 컨테이너)하면 결제가 계속 쌓이기만 해서 언젠가 힙을 채운다.
// 실 PG 처럼 영속화할 대상이 아니므로, 오래된 건을 버리는 편이 목의 성격에 맞는다.
// 버려진 결제를 조회하면 "없는 결제"가 되므로 상한은 넉넉히 잡는다.
public class BoundedStore<V> {

    private final Map<String, V> entries;

    public BoundedStore(int capacity) {
        // accessOrder=true 로 두면 조회도 최근 사용으로 쳐서, 오래 참조되지 않은 것부터 밀려난다
        this.entries = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > capacity;
            }
        });
    }

    public void put(String key, V value) {
        entries.put(key, value);
    }

    public Optional<V> get(String key) {
        return Optional.ofNullable(entries.get(key));
    }

    public boolean containsKey(String key) {
        return entries.containsKey(key);
    }

    public void remove(String key) {
        entries.remove(key);
    }

    // 꺼내면서 지운다. 여럿이 동시에 불러도 값을 받는 쪽은 하나뿐이라,
    // "한 번만 처리해야 하는 일"의 소유권을 정하는 데 쓴다.
    public Optional<V> removeAndGet(String key) {
        return Optional.ofNullable(entries.remove(key));
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }
}
