package dev.paylab.mockpg.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// 재고를 줄이는 유일한 지점이라 경계값이 여기서 다 갈린다.
class ProductCatalogTest {

    @Test
    void 남은_수량보다_많이_요청하면_아무것도_줄이지_않는다() {
        ProductCatalog catalog = new ProductCatalog();
        catalog.resetStock("keyboard", 3);

        assertThat(catalog.reserve("keyboard", 4)).isFalse();
        assertThat(catalog.stockOf("keyboard")).as("실패했으면 재고를 건드리면 안 된다").isEqualTo(3);

        assertThat(catalog.reserve("keyboard", 3)).isTrue();
        assertThat(catalog.stockOf("keyboard")).isZero();
    }

    @Test
    void 없는_상품이나_0개_이하는_거절한다() {
        ProductCatalog catalog = new ProductCatalog();
        catalog.resetStock("keyboard", 5);

        assertThat(catalog.reserve("없는상품", 1)).isFalse();
        assertThat(catalog.reserve("keyboard", 0)).isFalse();
        assertThat(catalog.reserve("keyboard", -1)).isFalse();
        assertThat(catalog.stockOf("keyboard")).isEqualTo(5);
        assertThat(catalog.stockOf("없는상품")).isZero();
    }

    @Test
    void 복구는_잡았던_만큼만_되돌린다() {
        ProductCatalog catalog = new ProductCatalog();
        catalog.resetStock("keyboard", 5);
        catalog.reserve("keyboard", 2);

        catalog.release("keyboard", 2);
        assertThat(catalog.stockOf("keyboard")).isEqualTo(5);

        // 0 이하나 없는 상품은 무시한다 — 없는 재고를 만들어내면 안 된다
        catalog.release("keyboard", 0);
        catalog.release("keyboard", -3);
        catalog.release("없는상품", 5);
        assertThat(catalog.stockOf("keyboard")).isEqualTo(5);
    }

    @Test
    void 동시에_잡아도_재고보다_많이_나가지_않는다() throws Exception {
        ProductCatalog catalog = new ProductCatalog();
        catalog.resetStock("keyboard", 50);

        int threads = 200;
        AtomicInteger reserved = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                pool.execute(() -> {
                    try {
                        start.await();
                        if (catalog.reserve("keyboard", 1)) {
                            reserved.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(reserved.get()).isEqualTo(50);
        assertThat(catalog.stockOf("keyboard")).isZero();
    }
}
