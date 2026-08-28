package dev.paylab.mockpg.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// 부하 결과가 거짓말을 하지 않아야 한다 — 특히 오류를 성공이나 거절에 섞으면
// "이중 판매 없음" 판정이 실제와 어긋난다.
class LoadRunnerTest {

    @Test
    void 성공과_거절을_섞지_않고_센다() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        LoadRunner.Result result = new LoadRunner().run(10, () -> calls.incrementAndGet() % 2 == 0);

        assertThat(calls.get()).isEqualTo(10);
        assertThat(result.success() + result.rejected() + result.failed()).isEqualTo(10);
        assertThat(result.success()).isEqualTo(5);
        assertThat(result.rejected()).isEqualTo(5);
        assertThat(result.failed()).isZero();
    }

    @Test
    void 예외는_거절이_아니라_오류로_따로_센다() throws Exception {
        LoadRunner.Result result = new LoadRunner().run(6, () -> {
            throw new IllegalStateException("터짐");
        });

        assertThat(result.failed()).as("오류를 거절로 세면 성공률이 거짓이 된다").isEqualTo(6);
        assertThat(result.rejected()).isZero();
        assertThat(result.success()).isZero();
    }

    @Test
    void 모든_요청이_실행된다() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        LoadRunner.Result result = new LoadRunner().run(120, () -> {
            calls.incrementAndGet();
            return true;
        });

        // 고정 풀이면 일부가 큐에서 대기해 여기서 어긋난다
        assertThat(calls.get()).isEqualTo(120);
        assertThat(result.success()).isEqualTo(120);
        assertThat(result.users()).isEqualTo(120);
    }

    @Test
    void 지연_통계는_최대값을_넘지_않는다() throws Exception {
        LoadRunner.Result result = new LoadRunner().run(20, () -> {
            Thread.sleep(5);
            return true;
        });

        assertThat(result.p50()).isLessThanOrEqualTo(result.p95());
        assertThat(result.p95()).isLessThanOrEqualTo(result.max());
        assertThat(result.throughputPerSecond()).isPositive();
    }
}
