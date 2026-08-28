package dev.paylab.mockpg.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

// 로그 버퍼는 상시 구동을 전제로 하므로 무한히 자라면 안 되고,
// 화면 하나가 끊겨도 다른 화면의 구독이 끊기면 안 된다.
class LogBufferTest {

    @Test
    void 상한을_넘으면_오래된_줄부터_버린다() {
        LogBuffer buffer = new LogBuffer();
        for (int i = 0; i < 600; i++) {
            buffer.append("line " + i);
        }

        List<String> recent = buffer.recent();
        assertThat(recent).hasSize(500);
        assertThat(recent.get(0)).isEqualTo("line 100");
        assertThat(recent.get(recent.size() - 1)).isEqualTo("line 599");
    }

    @Test
    void 구독자에게_실시간으로_전달된다() {
        LogBuffer buffer = new LogBuffer();
        List<String> received = new ArrayList<>();
        buffer.subscribe(received::add);

        buffer.append("첫 줄");
        buffer.append("둘째 줄");

        assertThat(received).containsExactly("첫 줄", "둘째 줄");
    }

    @Test
    void 화면_하나가_끊겨도_다른_화면은_계속_받는다() {
        LogBuffer buffer = new LogBuffer();
        List<String> alive = new CopyOnWriteArrayList<>();
        Consumer<String> broken = line -> {
            throw new IllegalStateException("연결 끊김");
        };
        buffer.subscribe(broken);
        buffer.subscribe(alive::add);

        buffer.append("한 줄");
        buffer.append("두 줄");

        assertThat(alive).containsExactly("한 줄", "두 줄");
    }

    @Test
    void 구독을_해제하면_더_받지_않는다() {
        LogBuffer buffer = new LogBuffer();
        List<String> received = new ArrayList<>();
        Consumer<String> listener = received::add;

        buffer.subscribe(listener);
        buffer.append("받는다");
        buffer.unsubscribe(listener);
        buffer.append("안 받는다");

        assertThat(received).containsExactly("받는다");
    }

    @Test
    void 동시에_쏟아져도_줄이_유실되거나_상한을_넘지_않는다() throws Exception {
        LogBuffer buffer = new LogBuffer();
        int writers = 50;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(writers);

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < writers; i++) {
                int id = i;
                pool.execute(() -> {
                    try {
                        start.await();
                        for (int n = 0; n < 20; n++) {
                            buffer.append(id + "-" + n);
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

        // 50 x 20 = 1000줄을 넣었으니 상한인 500줄만 남는다
        assertThat(buffer.recent()).hasSize(500);
    }
}
