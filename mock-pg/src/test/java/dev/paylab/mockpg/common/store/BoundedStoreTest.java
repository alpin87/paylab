package dev.paylab.mockpg.common.store;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// 상시 구동 시 메모리가 무한히 늘지 않는다는 성질을 증명한다.
// 이 성질은 나스 배포의 전제라 테스트가 없으면 상한이 실제로 도는지 알 수 없다.
class BoundedStoreTest {

    @Test
    void 상한을_넘으면_가장_오래_손대지_않은_것부터_버린다() {
        BoundedStore<String> store = new BoundedStore<>(3);
        store.put("a", "1");
        store.put("b", "2");
        store.put("c", "3");

        store.put("d", "4");

        assertThat(store.size()).isEqualTo(3);
        assertThat(store.get("a")).isEmpty();
        assertThat(store.get("d")).contains("4");
    }

    @Test
    void 최근에_조회한_항목은_살아남는다() {
        BoundedStore<String> store = new BoundedStore<>(3);
        store.put("a", "1");
        store.put("b", "2");
        store.put("c", "3");

        // a 를 다시 조회하면 최근 사용으로 올라가고, 그다음 밀려나는 건 b 다
        assertThat(store.get("a")).contains("1");
        store.put("d", "4");

        assertThat(store.get("a")).contains("1");
        assertThat(store.get("b")).isEmpty();
    }

    @Test
    void 상한_이하에서는_아무것도_버리지_않는다() {
        BoundedStore<String> store = new BoundedStore<>(100);
        for (int i = 0; i < 100; i++) {
            store.put("k" + i, "v" + i);
        }

        assertThat(store.size()).isEqualTo(100);
        assertThat(store.get("k0")).contains("v0");
    }
}
