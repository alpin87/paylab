package dev.paylab.mockpg.kakao;

import static org.assertj.core.api.Assertions.assertThat;

import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.error.KakaoException;
import dev.paylab.mockpg.kakao.repository.KakaoPaymentRepository;
import dev.paylab.mockpg.kakao.service.KakaoPaymentService;
import dev.paylab.mockpg.common.concurrent.KeyedLock;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// tid 단위 락 직렬화가 카카오에서도 지켜지는지 증명한다.
// 이 테스트가 없으면 누가 검증을 락 밖으로 빼도 API 테스트는 전부 통과한다.
class KakaoPaymentServiceConcurrencyTest {

    private KakaoPaymentService newService() {
        return new KakaoPaymentService(new KakaoPaymentRepository(10000), new KeyedLock(), Clock.systemUTC());
    }

    private void runConcurrently(int threads, Runnable task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            pool.execute(() -> {
                ready.countDown();
                try {
                    start.await();
                    task.run();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        // 반환값을 버리면 스레드가 다 끝나지 않아도 조용히 넘어간다
        assertThat(ready.await(5, TimeUnit.SECONDS)).as("모든 스레드가 출발선에 도달").isTrue();
        start.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).as("모든 스레드가 완료").isTrue();
        pool.shutdownNow();
    }

    @Test
    void 같은_tid_동시_승인_20건_중_정확히_1건만_성공한다() throws Exception {
        KakaoPaymentService service = newService();
        KakaoPayment ready = service.ready("TC0ONETIME", "order_1", "user_1", "초코파이",
                1, 10000, 0, null, "MONEY", null);

        var success = new AtomicInteger();
        var rejected = new AtomicInteger();
        runConcurrently(20, () -> {
            try {
                service.approve("TC0ONETIME", ready.tid(), "order_1", "user_1", "tok", null);
                success.incrementAndGet();
            } catch (KakaoException e) {
                rejected.incrementAndGet();
            }
        });

        assertThat(success.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(19);
    }

    @Test
    void 동시_부분취소의_합계가_원금을_넘지_않는다() throws Exception {
        KakaoPaymentService service = newService();
        KakaoPayment ready = service.ready("TC0ONETIME", "order_1", "user_1", "초코파이",
                1, 10000, 0, null, "MONEY", null);
        service.approve("TC0ONETIME", ready.tid(), "order_1", "user_1", "tok", null);

        var success = new AtomicInteger();
        // 1000원씩 30건이 동시에 들어와도 10건까지만 성공해야 한다
        runConcurrently(30, () -> {
            try {
                service.cancel("TC0ONETIME", ready.tid(), 1000, 0, null);
                success.incrementAndGet();
            } catch (KakaoException e) {
                // 한도 초과 거절
            }
        });

        KakaoPayment finalState = service.findByTid("TC0ONETIME", ready.tid());
        assertThat(success.get()).isEqualTo(10);
        assertThat(finalState.canceledAmount()).isEqualTo(10000);
        assertThat(finalState.cancelableAmount()).isZero();
        // 승인 1건 + 취소 10건
        assertThat(finalState.actions()).hasSize(11);
    }
}
