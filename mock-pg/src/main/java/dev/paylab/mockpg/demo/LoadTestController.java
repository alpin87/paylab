package dev.paylab.mockpg.demo;

import dev.paylab.mockpg.common.config.PublicBaseUrl;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 사용자가 규모를 정해 부하를 걸어보는 화면. 재고를 정해두고 그보다 많은 사람이
// 동시에 사면 어떻게 되는지 — 이중 판매가 나는지 — 를 눈으로 확인하는 것이 목적이다.
//
// 상점(재고 CAS)과 PG(승인 원자성)를 한 번에 태우므로, 둘 중 하나만 안전해도
// 재고가 음수가 되거나 판매 합계가 재고를 넘는다.
@RestController
public class LoadTestController {

    private static final Logger log = LoggerFactory.getLogger("flow");
    private static final MediaType HTML_UTF8 =
            new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

    private final ProductCatalog catalog;
    private final LoadRunner runner;
    private final PublicBaseUrl baseUrl;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public LoadTestController(ProductCatalog catalog, LoadRunner runner, PublicBaseUrl baseUrl) {
        this.catalog = catalog;
        this.runner = runner;
        this.baseUrl = baseUrl;
    }

    @GetMapping(value = "/mock/demo/load", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> form() {
        return html(LoadTestPage.form(catalog.all(), null, null));
    }

    @PostMapping(value = "/mock/demo/load", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> run(@RequestParam String productId,
                                      @RequestParam int users,
                                      @RequestParam(defaultValue = "1") int quantity,
                                      @RequestParam int stock) throws Exception {
        Product product = catalog.find(productId).orElse(null);
        if (product == null || users <= 0 || users > LoadRunner.MAX_USERS
                || quantity <= 0 || stock < 0) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .contentType(HTML_UTF8)
                    .body(LoadTestPage.form(catalog.all(), null,
                            "동시 사용자는 1~" + LoadRunner.MAX_USERS + "명, 수량은 1개 이상,"
                                    + " 재고는 0 이상이어야 합니다."));
        }

        catalog.resetStock(productId, stock);
        log.info("[load ]   부하 시작 상품={} 동시사용자={} 1인수량={} 재고={}",
                product.name(), users, quantity, stock);

        LoadRunner.Result result = runner.run(users, () -> buyOnce(productId, quantity));

        int remaining = catalog.stockOf(productId);
        int sold = stock - remaining;
        log.info("[load ]   부하 끝 성공={} 거절={} 오류={} 판매수량={} 남은재고={} ({}ms)",
                result.success(), result.rejected(), result.failed(), sold, remaining,
                result.elapsedMillis());

        return html(LoadTestPage.form(catalog.all(),
                new LoadTestPage.Outcome(product, result, quantity, stock, sold, remaining), null));
    }

    // 주문 → 결제창 → 승인까지 한 명의 구매를 끝까지 태운다 (가맹점이 하는 그대로)
    private boolean buyOnce(String productId, int quantity) throws Exception {
        HttpResponse<String> ordered = postForm("/mock/demo/order",
                "productId=" + productId + "&quantity=" + quantity);
        if (ordered.statusCode() != 200) {
            return false;  // 재고 부족으로 주문 자체가 거절됐다
        }
        String orderId = extract(ordered.body(), "name=\"orderId\" value=\"");

        Map<String, String> params = queryOf(postForm("/mock/demo/pay/toss", "orderId=" + orderId)
                .headers().firstValue("Location").orElseThrow());

        String returnUrl = postForm("/mock/toss/checkout/success",
                "orderId=" + orderId + "&amount=" + params.get("amount")
                        + "&successUrl=" + URLEncoder.encode(params.get("successUrl"), StandardCharsets.UTF_8))
                .headers().firstValue("Location").orElseThrow();

        HttpResponse<String> result = httpClient.send(
                HttpRequest.newBuilder(URI.create(returnUrl)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        return result.body().contains("결제가 완료됐습니다");
    }

    private HttpResponse<String> postForm(String path, String form) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create(baseUrl.resolve(path)))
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

    private static String extract(String body, String marker) {
        int at = body.indexOf(marker);
        return at < 0 ? null : body.substring(at + marker.length(), body.indexOf('"', at + marker.length()));
    }

    private ResponseEntity<String> html(String body) {
        return ResponseEntity.ok().contentType(HTML_UTF8).body(body);
    }
}
