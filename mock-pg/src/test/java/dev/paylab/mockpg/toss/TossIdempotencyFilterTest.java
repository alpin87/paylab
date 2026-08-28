package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.paylab.mockpg.common.concurrent.KeyedLock;
import dev.paylab.mockpg.toss.controller.TossIdempotencyFilter;
import dev.paylab.mockpg.toss.repository.TossIdempotencyRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

// 필터 단위 경계 검증. API 로는 만들기 어려운 상황(처리 중 예외, TTL 경과)을 직접 만든다.
class TossIdempotencyFilterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private MockHttpServletRequest post(String key) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/payments/confirm");
        request.addHeader("Authorization", "Basic dGVzdA==");
        request.addHeader("Idempotency-Key", key);
        return request;
    }

    @Test
    void 처리_중_예외가_나면_그_멱등키가_영구히_막히지_않는다() throws Exception {
        Clock clock = Clock.systemUTC();
        TossIdempotencyRepository repository = new TossIdempotencyRepository(100, 15, clock);
        TossIdempotencyFilter filter = new TossIdempotencyFilter(repository, new KeyedLock(), clock);

        // 첫 요청이 처리 도중 터진다
        assertThatThrownBy(() -> filter.doFilter(post("key-boom"), new MockHttpServletResponse(),
                (req, res) -> {
                    throw new IllegalStateException("처리 중 폭발");
                }))
                .hasMessage("처리 중 폭발");

        // 같은 키로 다시 시도했을 때 409 에 갇히면 안 된다 — 실제 처리로 넘어가야 한다
        MockHttpServletResponse retry = new MockHttpServletResponse();
        boolean[] reachedChain = {false};
        filter.doFilter(post("key-boom"), retry, (req, res) -> {
            reachedChain[0] = true;
            res.setContentType("application/json");
            res.getWriter().write("{\"ok\":true}");
        });

        assertThat(retry.getStatus()).isNotEqualTo(409);
        assertThat(reachedChain[0]).as("재시도가 실제 처리에 도달해야 한다").isTrue();
    }

    @Test
    void 유효기간이_지난_기록은_재생하지_않고_새로_처리한다() throws Exception {
        // TTL 을 0일로 두면 저장 직후부터 만료다
        Clock clock = Clock.systemUTC();
        TossIdempotencyRepository repository = new TossIdempotencyRepository(100, 0, clock);
        TossIdempotencyFilter filter = new TossIdempotencyFilter(repository, new KeyedLock(), clock);

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(post("key-ttl"), first, (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write("{\"n\":1}");
        });

        MockHttpServletResponse second = new MockHttpServletResponse();
        boolean[] reachedChain = {false};
        filter.doFilter(post("key-ttl"), second, (req, res) -> {
            reachedChain[0] = true;
            res.setContentType("application/json");
            res.getWriter().write("{\"n\":2}");
        });

        assertThat(reachedChain[0]).as("만료된 기록은 재생 대상이 아니다").isTrue();
        assertThat(second.getContentAsString()).contains("\"n\":2");
    }

    @Test
    void 유효기간_안이면_재생한다() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-08-28T00:00:00Z"), ZoneOffset.UTC);
        TossIdempotencyRepository repository = new TossIdempotencyRepository(100, 15, fixed);
        TossIdempotencyFilter filter = new TossIdempotencyFilter(repository, new KeyedLock(), fixed);

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(post("key-alive"), first, (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write("{\"n\":1}");
        });

        // 14일 뒤 — 아직 만료 전이다
        Clock later = Clock.offset(fixed, Duration.ofDays(14));
        TossIdempotencyFilter laterFilter = new TossIdempotencyFilter(repository, new KeyedLock(), later);
        MockHttpServletResponse second = new MockHttpServletResponse();
        boolean[] reachedChain = {false};
        laterFilter.doFilter(post("key-alive"), second, (req, res) -> reachedChain[0] = true);

        assertThat(reachedChain[0]).as("유효기간 안에서는 실제 처리가 일어나지 않는다").isFalse();
        assertThat(second.getContentAsString()).contains("\"n\":1");
    }
}
