package dev.paylab.mockpg.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// 재고 복구는 정확히 한 번만 일어나야 한다.
// 두 번 돌려주면 팔지도 않은 재고가 생기고(재고 부풀리기), 결제된 주문의 재고까지
// 돌려주면 같은 물건을 두 번 팔게 된다. 둘 다 "재고보다 많이 팔린다"의 다른 얼굴이다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"server.port=18194", "logging.level.flow=WARN"})
class StockReleaseTest {

    private static final int PORT = 18194;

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
        catalog.resetStock("keyboard", 10);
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
        return body.substring(at + marker.length(), body.indexOf('"', at + marker.length()));
    }

    private String order(int quantity) throws Exception {
        HttpResponse<String> ordered = postForm("/mock/demo/order",
                "productId=keyboard&quantity=" + quantity);
        assertThat(ordered.statusCode()).isEqualTo(200);
        return extract(ordered.body(), "name=\"orderId\" value=\"");
    }

    private String failUrlOf(String orderId) throws Exception {
        Map<String, String> params = queryOf(postForm("/mock/demo/pay/toss", "orderId=" + orderId)
                .headers().firstValue("Location").orElseThrow());
        return params.get("failUrl");
    }

    @Test
    void 같은_주문의_실패_페이지를_여러_번_열어도_재고는_한_번만_돌아온다() throws Exception {
        String orderId = order(3);
        assertThat(catalog.stockOf("keyboard")).isEqualTo(7);
        String failUrl = failUrlOf(orderId);

        // 사용자가 새로고침을 여러 번 누른 상황
        for (int i = 0; i < 5; i++) {
            get(failUrl + "&code=PAY_PROCESS_ABORTED&message=중단");
        }

        assertThat(catalog.stockOf("keyboard"))
                .as("여러 번 열어도 잡았던 3개만 돌아와야 한다").isEqualTo(10);
    }

    @Test
    void 동시에_들어온_실패_요청도_재고를_한_번만_돌려준다() throws Exception {
        String orderId = order(4);
        assertThat(catalog.stockOf("keyboard")).isEqualTo(6);
        String failUrl = failUrlOf(orderId) + "&code=PAY_PROCESS_ABORTED&message=중단";

        int concurrent = 20;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(concurrent);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < concurrent; i++) {
                pool.execute(() -> {
                    try {
                        start.await();
                        get(failUrl);
                    } catch (Exception e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(catalog.stockOf("keyboard"))
                .as("동시에 들어와도 재고가 부풀지 않아야 한다").isEqualTo(10);
    }

    @Test
    void 결제가_성공한_주문의_재고는_돌려주지_않는다() throws Exception {
        String orderId = order(2);
        assertThat(catalog.stockOf("keyboard")).isEqualTo(8);

        Map<String, String> params = queryOf(postForm("/mock/demo/pay/toss", "orderId=" + orderId)
                .headers().firstValue("Location").orElseThrow());

        // 정상 결제
        String returnUrl = postForm("/mock/toss/checkout/success",
                "orderId=" + orderId + "&amount=" + params.get("amount")
                        + "&successUrl=" + URLEncoder.encode(params.get("successUrl"), StandardCharsets.UTF_8))
                .headers().firstValue("Location").orElseThrow();
        assertThat(get(returnUrl).body()).contains("결제가 완료됐습니다");
        assertThat(catalog.stockOf("keyboard")).isEqualTo(8);

        // 결제까지 끝난 주문번호로 실패 페이지를 열어도 재고가 늘면 안 된다
        get(params.get("failUrl") + "&code=PAY_PROCESS_ABORTED&message=중단");

        assertThat(catalog.stockOf("keyboard"))
                .as("이미 판 물건의 재고가 되살아나면 같은 물건을 두 번 팔게 된다").isEqualTo(8);
    }
}
