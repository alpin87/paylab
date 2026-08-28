package dev.paylab.mockpg.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// 데모 상점은 가맹점 역할이라 PG 를 HTTP 로 호출한다 — 실제 포트가 필요하고,
// 목이 자기 자신을 부르므로 public-base-url 도 그 포트를 가리켜야 한다.
// 상품 → PG 선택 → 결제창 → 승인까지 전 구간이 실제로 이어지는지가 증명 대상이다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = "server.port=18191")
class DemoShopTest {

    private static final int PORT = 18191;

    @DynamicPropertySource
    static void baseUrl(DynamicPropertyRegistry registry) {
        registry.add("mockpg.public-base-url", () -> "http://127.0.0.1:" + PORT);
    }

    @LocalServerPort
    int port;

    HttpClient client;

    @Autowired
    ProductCatalog catalog;

    @BeforeEach
    void setUp() {
        // 다른 테스트가 재고를 소진했을 수 있다 — 이 테스트의 전제를 스스로 세운다
        catalog.resetStock("keyboard", 100);
        // 리다이렉트를 따라가지 않는다 — 각 단계의 Location 을 직접 확인해야 한다
        client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + PORT + path);
    }

    private HttpResponse<String> get(String url) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postForm(String path, String form) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                        .build(),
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

    private String newOrderId() throws Exception {
        HttpResponse<String> choice = postForm("/mock/demo/order", "productId=keyboard&quantity=1");
        assertThat(choice.statusCode()).isEqualTo(200);
        // PG 선택 화면에 주문번호가 숨은 필드로 실려 있다
        String body = choice.body();
        int at = body.indexOf("name=\"orderId\" value=\"");
        return body.substring(at + 22, body.indexOf('"', at + 22));
    }

    @Test
    void 상품_페이지에서_구매를_누르면_PG_를_고르는_화면이_나온다() throws Exception {
        assertThat(get("http://127.0.0.1:" + PORT + "/mock/demo").body())
                .contains("기계식 키보드")
                .contains("바로 구매")
                // 화면이 있어도 갈 길이 없으면 없는 것과 같다
                .contains("/mock/demo/load");

        HttpResponse<String> choice = postForm("/mock/demo/order", "productId=keyboard&quantity=1");
        assertThat(choice.body())
                .contains("토스페이먼츠로 결제")
                .contains("카카오페이로 결제");
    }

    @Test
    void 토스로_고르면_결제창을_거쳐_승인까지_이어진다() throws Exception {
        String orderId = newOrderId();

        // PG 선택 → 토스 결제창으로
        HttpResponse<String> toCheckout = postForm("/mock/demo/pay/toss", "orderId=" + orderId);
        assertThat(toCheckout.statusCode()).isEqualTo(303);
        String checkoutUrl = toCheckout.headers().firstValue("Location").orElseThrow();
        assertThat(checkoutUrl).contains("/mock/toss/checkout");
        assertThat(get(checkoutUrl).body()).contains("MOCK").contains("기계식 키보드");

        // 결제창의 "결제하기" → 가맹점 successUrl 로
        Map<String, String> checkoutParams = queryOf(checkoutUrl);
        HttpResponse<String> paid = postForm("/mock/toss/checkout/success",
                "orderId=" + orderId + "&amount=29900&successUrl="
                        + java.net.URLEncoder.encode(checkoutParams.get("successUrl"), StandardCharsets.UTF_8));
        assertThat(paid.statusCode()).isEqualTo(303);
        String returnUrl = paid.headers().firstValue("Location").orElseThrow();
        assertThat(returnUrl).contains("/mock/demo/return/toss");
        assertThat(queryOf(returnUrl)).containsKeys("orderId", "paymentKey", "amount");

        // 가맹점이 받은 값으로 승인까지 — 결과 화면에 승인 상태가 보인다
        String result = get(returnUrl).body();
        assertThat(result).contains("결제가 완료됐습니다").contains("DONE").contains(orderId);
    }

    @Test
    void 카카오로_고르면_ready_승인_2단계를_거쳐_완료된다() throws Exception {
        String orderId = newOrderId();

        HttpResponse<String> toCheckout = postForm("/mock/demo/pay/kakao", "orderId=" + orderId);
        assertThat(toCheckout.statusCode()).isEqualTo(303);
        String checkoutUrl = toCheckout.headers().firstValue("Location").orElseThrow();
        assertThat(checkoutUrl).contains("/mock/kakao/checkout/");

        String tid = checkoutUrl.substring(checkoutUrl.lastIndexOf('/') + 1);
        HttpResponse<String> approved = postForm("/mock/kakao/checkout/" + tid + "/approve", "");
        assertThat(approved.statusCode()).isEqualTo(303);
        String returnUrl = approved.headers().firstValue("Location").orElseThrow();
        // 카카오는 pg_token 만 돌려준다 — tid 는 가맹점이 주문번호로 기억해 둔 것을 쓴다
        assertThat(queryOf(returnUrl)).containsKeys("orderId", "pg_token");

        String result = get(returnUrl).body();
        assertThat(result).contains("결제가 완료됐습니다").contains("29900원").contains(tid);
    }

    @Test
    void 결제창에서_취소하면_실패_화면에_규격대로_표시된다() throws Exception {
        String orderId = newOrderId();
        HttpResponse<String> toCheckout = postForm("/mock/demo/pay/toss", "orderId=" + orderId);
        Map<String, String> params = queryOf(toCheckout.headers().firstValue("Location").orElseThrow());

        HttpResponse<String> canceled = postForm("/mock/toss/checkout/cancel",
                "failUrl=" + java.net.URLEncoder.encode(params.get("failUrl"), StandardCharsets.UTF_8));
        String returnUrl = canceled.headers().firstValue("Location").orElseThrow();

        // PG 는 사용자 취소에 orderId 를 붙이지 않는다(규격) — 붙어 있는 것은
        // 가맹점이 자기 failUrl 에 미리 넣어둔 자기 주문번호다. 그래야 재고를 되돌릴 수 있다.
        assertThat(queryOf(returnUrl)).containsKeys("code", "message");

        String result = get(returnUrl).body();
        assertThat(result).contains("결제가 완료되지 않았습니다").contains("PAY_PROCESS_CANCELED");

        // 결제가 안 됐으니 잡아둔 재고가 돌아와야 한다
        assertThat(catalog.stockOf("keyboard")).isEqualTo(100);
    }
}
