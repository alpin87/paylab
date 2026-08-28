package dev.paylab.mockpg.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// 부하를 걸었을 때 재고보다 많이 팔리지 않는다는 것을 증명한다.
// 결제까지 태우므로 상점(재고)과 PG(승인 원자성)가 함께 검증된다 —
// 둘 중 하나만 안전해도 이중 판매가 나기 때문이다.
//
// 지연·처리량은 함께 출력하되 단언하지 않는다. 머신마다 값이 달라 단언하면
// 환경 탓으로 깨지는 테스트가 되고, 그건 증명이 아니라 잡음이다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"server.port=18192", "logging.level.flow=WARN"})
class DemoShopLoadTest {

    private static final int PORT = 18192;

    @DynamicPropertySource
    static void baseUrl(DynamicPropertyRegistry registry) {
        registry.add("mockpg.public-base-url", () -> "http://127.0.0.1:" + PORT);
    }

    @Autowired
    ProductCatalog catalog;

    HttpClient client;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private HttpResponse<String> postForm(String path, String form) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + PORT + path))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String url) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, String> queryOf(String url) {
        Map<String, String> params = new HashMap<>();
        String query = URI.create(url).getRawQuery();
        if (query == null) {
            return params;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            params.put(pair.substring(0, eq),
                    java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return params;
    }

    private static String extract(String body, String marker) {
        int at = body.indexOf(marker);
        return at < 0 ? null : body.substring(at + marker.length(), body.indexOf('"', at + marker.length()));
    }

    // 주문 → 결제창 → 승인까지 한 명의 구매를 끝까지 태운다
    private boolean buyOnce(String productId, int quantity) throws Exception {
        HttpResponse<String> ordered = postForm("/mock/demo/order",
                "productId=" + productId + "&quantity=" + quantity);
        if (ordered.statusCode() != 200) {
            return false;  // 재고 부족으로 주문 자체가 거절됐다
        }
        String orderId = extract(ordered.body(), "name=\"orderId\" value=\"");

        String checkoutUrl = postForm("/mock/demo/pay/toss", "orderId=" + orderId)
                .headers().firstValue("Location").orElseThrow();
        Map<String, String> params = queryOf(checkoutUrl);

        String returnUrl = postForm("/mock/toss/checkout/success",
                "orderId=" + orderId + "&amount=" + params.get("amount")
                        + "&successUrl=" + URLEncoder.encode(params.get("successUrl"), StandardCharsets.UTF_8))
                .headers().firstValue("Location").orElseThrow();

        return get(returnUrl).body().contains("결제가 완료됐습니다");
    }

    private record Report(int success, int rejected, long elapsedMillis, List<Long> latencies) {

        void print(String title) {
            List<Long> sorted = latencies.stream().sorted().toList();
            long p50 = sorted.isEmpty() ? 0 : sorted.get(sorted.size() / 2);
            long p95 = sorted.isEmpty() ? 0 : sorted.get((int) (sorted.size() * 0.95));
            long max = sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1);
            int total = success + rejected;
            System.out.printf("""

                    ── %s ─────────────────────────────
                      요청 %d건 · 성공 %d · 거절 %d
                      소요 %dms · 처리량 %.0f건/초
                      지연 p50 %dms · p95 %dms · 최대 %dms
                    """, title, total, success, rejected, elapsedMillis,
                    elapsedMillis == 0 ? 0.0 : total * 1000.0 / elapsedMillis, p50, p95, max);
        }
    }

    private Report load(int threads, ThrowingRunnable task) throws Exception {
        // 요청 수만큼 실제로 동시에 출발해야 경합이 생긴다.
        // 고정 풀로 제한하면 나머지는 큐에서 대기해 출발선에 모이지 못한다.
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Long> latencies = java.util.Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threads; i++) {
            pool.execute(() -> {
                ready.countDown();
                try {
                    start.await();
                    long at = System.nanoTime();
                    boolean ok = task.run();
                    latencies.add((System.nanoTime() - at) / 1_000_000);
                    if (ok) {
                        success.incrementAndGet();
                    } else {
                        rejected.incrementAndGet();
                    }
                } catch (Exception e) {
                    rejected.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        long startedAt = System.nanoTime();
        start.countDown();
        assertThat(done.await(60, TimeUnit.SECONDS)).as("모든 요청이 끝나야 한다").isTrue();
        pool.shutdownNow();
        return new Report(success.get(), rejected.get(),
                (System.nanoTime() - startedAt) / 1_000_000, latencies);
    }

    interface ThrowingRunnable {
        boolean run() throws Exception;
    }

    @Test
    void 재고_10개에_동시_구매_100건이면_정확히_10건만_팔린다() throws Exception {
        catalog.resetStock("keyboard", 10);

        Report report = load(100, () -> buyOnce("keyboard", 1));
        report.print("재고 10 · 동시 구매 100");

        assertThat(report.success()).isEqualTo(10);
        assertThat(report.rejected()).isEqualTo(90);
        assertThat(catalog.stockOf("keyboard")).isZero();
    }

    @Test
    void 수량이_섞여도_판매_합계가_재고를_넘지_않는다() throws Exception {
        catalog.resetStock("mouse", 12);

        // 1~3개를 섞어 산다. 합계가 12를 넘을 수 없다는 것이 성질이다.
        AtomicInteger sold = new AtomicInteger();
        Report report = load(40, () -> {
            int quantity = 1 + (int) (Thread.currentThread().threadId() % 3);
            boolean ok = buyOnce("mouse", quantity);
            if (ok) {
                sold.addAndGet(quantity);
            }
            return ok;
        });
        report.print("재고 12 · 수량 1~3개 섞어 40건");

        assertThat(sold.get()).isLessThanOrEqualTo(12);
        assertThat(catalog.stockOf("mouse")).isEqualTo(12 - sold.get());
        assertThat(catalog.stockOf("mouse")).isNotNegative();
    }

    @Test
    void 서로_다른_상품은_서로의_재고에_영향을_주지_않는다() throws Exception {
        catalog.resetStock("keyboard", 5);
        catalog.resetStock("monitor", 2);

        Report report = load(40, () -> {
            String productId = Thread.currentThread().threadId() % 2 == 0 ? "keyboard" : "monitor";
            return buyOnce(productId, 1);
        });
        report.print("키보드 5 · 모니터 2 · 동시 40건");

        assertThat(catalog.stockOf("keyboard")).isNotNegative();
        assertThat(catalog.stockOf("monitor")).isNotNegative();
        // 두 상품이 팔린 만큼만 줄었다
        int keyboardSold = 5 - catalog.stockOf("keyboard");
        int monitorSold = 2 - catalog.stockOf("monitor");
        assertThat(keyboardSold + monitorSold).isEqualTo(report.success());
    }

    @Test
    void 결제가_실패하면_잡아둔_재고가_돌아온다() throws Exception {
        catalog.resetStock("monitor", 3);

        HttpResponse<String> ordered = postForm("/mock/demo/order", "productId=monitor&quantity=2");
        assertThat(ordered.statusCode()).isEqualTo(200);
        assertThat(catalog.stockOf("monitor")).isEqualTo(1);

        String orderId = extract(ordered.body(), "name=\"orderId\" value=\"");
        Map<String, String> params = queryOf(postForm("/mock/demo/pay/toss", "orderId=" + orderId)
                .headers().firstValue("Location").orElseThrow());

        // 사용자가 결제창에서 취소한다
        String returnUrl = postForm("/mock/toss/checkout/cancel",
                "failUrl=" + URLEncoder.encode(params.get("failUrl"), StandardCharsets.UTF_8))
                .headers().firstValue("Location").orElseThrow();
        get(returnUrl);

        assertThat(catalog.stockOf("monitor")).as("잡아둔 재고가 돌아와야 한다").isEqualTo(3);
    }
}
