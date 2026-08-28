package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;

import dev.paylab.mockpg.toss.domain.Cancel;
import dev.paylab.mockpg.toss.domain.PaymentStatus;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.error.TossException;
import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import dev.paylab.mockpg.toss.service.TossPaymentService;
import dev.paylab.mockpg.common.concurrent.KeyedLock;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// 목 서버 스스로가 지켜야 하는 동시성 성질.
// 이 계층이 직렬화를 보장해야 payment-core 의 B2·B5 증명이 이 위에서 성립한다.
class TossPaymentServiceConcurrencyTest {

    private TossPaymentService newService() {
        return new TossPaymentService(new TossPaymentRepository(10000), new KeyedLock(), Clock.systemUTC());
    }

    @Test
    void 같은_paymentKey_동시_승인_32건_중_정확히_1건만_성공한다() throws Exception {
        var service = newService();
        int threads = 32;
        var success = new AtomicInteger();
        var duplicated = new AtomicInteger();
        runConcurrently(threads, () -> {
            try {
                service.confirm("pay_race", "order_race", 10000);
                success.incrementAndGet();
            } catch (TossException e) {
                if (e.code == TossErrorCode.ALREADY_PROCESSED_PAYMENT) duplicated.incrementAndGet();
            }
        });

        assertThat(success.get()).isEqualTo(1);
        assertThat(duplicated.get()).isEqualTo(threads - 1);
        assertThat(service.findByPaymentKey("pay_race").balanceAmount()).isEqualTo(10000);
    }

    @Test
    void 잔액_10000원에_동시_취소_6000원_2건_중_1건만_성공한다() throws Exception {
        var service = newService();
        service.confirm("pay_cc", "order_cc", 10000);
        var success = new AtomicInteger();
        var rejected = new AtomicInteger();
        runConcurrently(2, () -> {
            try {
                service.cancel("pay_cc", "동시 취소 경합", 6000L);
                success.incrementAndGet();
            } catch (TossException e) {
                if (e.code == TossErrorCode.NOT_CANCELABLE_AMOUNT) rejected.incrementAndGet();
            }
        });

        assertThat(success.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
        assertThat(service.findByPaymentKey("pay_cc").balanceAmount()).isEqualTo(4000);
    }

    @Test
    void 부분취소_동시_100건의_합계는_원금을_넘지_않는다() throws Exception {
        var service = newService();
        service.confirm("pay_many", "order_many", 10000);
        var success = new AtomicInteger();
        runConcurrently(100, () -> {
            try {
                service.cancel("pay_many", "소액 동시 취소", 500L);
                success.incrementAndGet();
            } catch (TossException ignored) {
            }
        });

        var payment = service.findByPaymentKey("pay_many");
        assertThat(success.get()).isEqualTo(20); // 10000 / 500
        assertThat(payment.balanceAmount()).isEqualTo(0);
        assertThat(payment.status()).isEqualTo(PaymentStatus.CANCELED);
        long canceledSum = payment.cancels().stream().mapToLong(Cancel::cancelAmount).sum();
        assertThat(canceledSum).isEqualTo(10000);
    }

    private void runConcurrently(int threads, Runnable task) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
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
        ready.await();
        start.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();
    }
}
