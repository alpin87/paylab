package dev.paylab.mockpg.demo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

// 사용자가 규모를 정해 부하를 걸 수 있게 하는 실행기.
//
// 가상 스레드를 쓴다 — 고정 풀로 제한하면 나머지 요청이 큐에서 기다려
// "동시 N명"이 아니라 "순차 N건"이 되어 경합이 재현되지 않는다.
@Component
public class LoadRunner {

    // 목 자신을 때리는 것이라 상한을 둔다. 로컬 전제 서버를 스스로 재우지 않기 위해서다.
    public static final int MAX_USERS = 500;

    public record Result(int users, int success, int rejected, int failed,
                         long elapsedMillis, long p50, long p95, long max) {

        public double throughputPerSecond() {
            int total = success + rejected + failed;
            return elapsedMillis == 0 ? 0 : total * 1000.0 / elapsedMillis;
        }
    }

    public interface Attempt {
        // true = 구매 성공, false = 재고 부족 등으로 거절
        boolean run() throws Exception;
    }

    public Result run(int users, Attempt attempt) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(users);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(users);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        List<Long> latencies = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < users; i++) {
                pool.execute(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        long at = System.nanoTime();
                        boolean ok = attempt.run();
                        latencies.add((System.nanoTime() - at) / 1_000_000);
                        (ok ? success : rejected).incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        failed.incrementAndGet();
                    } catch (Exception e) {
                        // 재고 부족(거절)과 구분한다 — 오류를 성공률에 섞으면 결과가 거짓말이 된다
                        failed.incrementAndGet();
                    } finally {
                        done.countDown();
                    }
                });
            }
            // 다 같이 출발해야 "동시 N명"이 된다
            ready.await(30, TimeUnit.SECONDS);
            long startedAt = System.nanoTime();
            start.countDown();
            done.await(2, TimeUnit.MINUTES);
            long elapsed = (System.nanoTime() - startedAt) / 1_000_000;

            List<Long> sorted = latencies.stream().sorted().toList();
            return new Result(users, success.get(), rejected.get(), failed.get(), elapsed,
                    percentile(sorted, 0.50), percentile(sorted, 0.95),
                    sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1));
        }
    }

    private static long percentile(List<Long> sorted, double ratio) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = Math.min((int) (sorted.size() * ratio), sorted.size() - 1);
        return sorted.get(index);
    }
}
