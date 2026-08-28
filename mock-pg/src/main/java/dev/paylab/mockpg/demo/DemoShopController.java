package dev.paylab.mockpg.demo;

import dev.paylab.mockpg.common.config.PublicBaseUrl;
import dev.paylab.mockpg.common.store.BoundedStore;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 데모 상점 — 상품 → PG 선택 → 결제창 → 승인까지 실제 흐름을 눈으로 보여준다.
//
// 이 패키지는 PG 가 아니라 **가맹점** 역할이다. 목 안에 얹어 둔 것은 서버를 하나만 띄워
// 눌러볼 수 있게 하려는 편의이고, payment-core 가 생기면 그쪽 사용 예제로 옮긴다.
// 그래서 PG 를 직접 호출하지 않고 실제 가맹점처럼 **HTTP 로 API 를 호출**한다 —
// 인증 필터와 규격을 그대로 통과하는 경로여야 데모가 의미가 있다.
@RestController
public class DemoShopController {

    private static final Logger log = LoggerFactory.getLogger("flow");
    private static final MediaType HTML_UTF8 =
            new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);
    // 허구 문자열이다 (실키 커밋 금지 원칙)
    private static final String TOSS_AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));
    private static final String KAKAO_AUTH = "SECRET_KEY DEV_paylab_mock_key";
    private static final String KAKAO_CID = "TC0ONETIME";

    // 주문 한 건. 재고를 되돌리려면 무엇을 몇 개 잡았는지 기억해야 한다.
    record Order(String orderId, String productId, String productName, int quantity, long amount) {
    }

    private final ProductCatalog catalog;
    private final PublicBaseUrl baseUrl;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final BoundedStore<Order> orders = new BoundedStore<>(10000);
    // 카카오 결제창은 pg_token 만 돌려주고 tid 는 돌려주지 않는다(실물과 같다).
    // 가맹점이 ready 때 받은 tid 를 주문번호로 기억해 둬야 승인을 호출할 수 있다.
    private final BoundedStore<String> tidByOrderId = new BoundedStore<>(10000);

    public DemoShopController(ProductCatalog catalog, PublicBaseUrl baseUrl, ObjectMapper objectMapper) {
        this.catalog = catalog;
        this.baseUrl = baseUrl;
        this.objectMapper = objectMapper;
    }

    @GetMapping(value = "/mock/demo", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> catalogPage() {
        List<DemoPage.Row> rows = catalog.all().stream()
                .map(product -> new DemoPage.Row(product, catalog.stockOf(product.id())))
                .toList();
        return html(DemoPage.catalog(rows));
    }

    @PostMapping(value = "/mock/demo/order", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> order(@RequestParam String productId,
                                        @RequestParam(defaultValue = "1") int quantity) {
        Product product = catalog.find(productId).orElse(null);
        if (product == null || quantity <= 0) {
            return htmlStatus(HttpStatus.BAD_REQUEST,
                    DemoPage.result(false, "잘못된 주문입니다", DemoPage.row("상품", productId)));
        }
        // 재고는 결제 전에 잡는다. 결제가 안 되면 되돌린다.
        if (!catalog.reserve(productId, quantity)) {
            log.info("[shop ]   재고 부족 productId={} 요청={} 남은재고={}",
                    productId, quantity, catalog.stockOf(productId));
            return htmlStatus(HttpStatus.CONFLICT,
                    DemoPage.result(false, "재고가 부족합니다",
                            DemoPage.row("상품", product.name())
                                    + DemoPage.row("요청 수량", quantity + "개")
                                    + DemoPage.row("남은 재고", catalog.stockOf(productId) + "개")));
        }
        // 주문번호는 가맹점이 만든다 (토스 규격: 영문·숫자·-·_ 로 6~64자)
        String orderId = "order_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long amount = product.price() * quantity;
        orders.put(orderId, new Order(orderId, productId, product.name(), quantity, amount));
        log.info("[shop ]   주문 생성 orderId={} {} x{} = {}원 (재고 {} 남음)",
                orderId, product.name(), quantity, amount, catalog.stockOf(productId));
        return html(DemoPage.pgChoice(orderId, product.name(), quantity, amount));
    }

    @PostMapping("/mock/demo/pay/toss")
    public ResponseEntity<Void> payWithToss(@RequestParam String orderId) {
        Order order = orders.get(orderId).orElse(null);
        if (order == null) {
            return ResponseEntity.notFound().build();
        }
        String url = baseUrl.resolve("/mock/toss/checkout")
                + "?orderId=" + encode(orderId)
                + "&amount=" + order.amount()
                + "&orderName=" + encode(order.productName() + " x" + order.quantity())
                + "&successUrl=" + encode(baseUrl.resolve("/mock/demo/return/toss"))
                + "&failUrl=" + encode(baseUrl.resolve("/mock/demo/return/fail")
                        + "?orderId=" + encode(orderId));
        return seeOther(url);
    }

    @PostMapping("/mock/demo/pay/kakao")
    public ResponseEntity<Void> payWithKakao(@RequestParam String orderId) throws Exception {
        Order order = orders.get(orderId).orElse(null);
        if (order == null) {
            return ResponseEntity.notFound().build();
        }
        // 카카오는 결제창을 열기 전에 ready 로 tid 를 받아야 한다 (2단계 승인형)
        String body = """
                {"cid":"%s","partner_order_id":"%s","partner_user_id":"demo_user",
                 "item_name":"%s","quantity":%d,"total_amount":%d,"tax_free_amount":0,
                 "approval_url":"%s","cancel_url":"%s","fail_url":"%s"}"""
                .formatted(KAKAO_CID, orderId, order.productName(), order.quantity(), order.amount(),
                        baseUrl.resolve("/mock/demo/return/kakao") + "?orderId=" + encode(orderId),
                        baseUrl.resolve("/mock/demo/return/fail") + "?orderId=" + encode(orderId),
                        baseUrl.resolve("/mock/demo/return/fail") + "?orderId=" + encode(orderId));
        JsonNode ready = post("/online/v1/payment/ready", KAKAO_AUTH, body);
        tidByOrderId.put(orderId, ready.path("tid").asString());
        return seeOther(ready.path("next_redirect_pc_url").asString());
    }

    // 토스: 결제창이 준 paymentKey 로 가맹점 서버가 승인을 호출한다
    @GetMapping(value = "/mock/demo/return/toss", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> returnFromToss(@RequestParam String paymentKey,
                                                 @RequestParam String orderId,
                                                 @RequestParam long amount) throws Exception {
        JsonNode confirmed = post("/v1/payments/confirm", TOSS_AUTH,
                "{\"paymentKey\":\"%s\",\"orderId\":\"%s\",\"amount\":%d}"
                        .formatted(paymentKey, orderId, amount));
        if (confirmed.has("code")) {
            releaseStock(orderId, "승인 실패");
            return html(DemoPage.result(false, "승인 실패",
                    DemoPage.row("code", confirmed.path("code").asString())
                            + DemoPage.row("message", confirmed.path("message").asString())));
        }
        // 결제가 끝난 주문은 소비한다. 남겨두면 이 주문번호로 실패 페이지를 여는 것만으로
        // 이미 판 물건의 재고가 되살아나 같은 물건을 두 번 팔게 된다.
        Order order = orders.removeAndGet(orderId).orElse(null);
        return html(DemoPage.result(true, "결제가 완료됐습니다",
                DemoPage.row("PG", "토스페이먼츠")
                        + DemoPage.row("상품", order == null ? "-" : order.productName())
                        + DemoPage.row("수량", order == null ? "-" : order.quantity() + "개")
                        + DemoPage.row("상태", confirmed.path("status").asString())
                        + DemoPage.row("주문번호", confirmed.path("orderId").asString())
                        + DemoPage.row("결제금액", confirmed.path("totalAmount").asLong() + "원")
                        + DemoPage.row("paymentKey", confirmed.path("paymentKey").asString())
                        + DemoPage.row("승인시각", confirmed.path("approvedAt").asString())));
    }

    // 카카오: 결제창이 준 pg_token 으로 가맹점 서버가 승인을 호출한다
    @GetMapping(value = "/mock/demo/return/kakao", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> returnFromKakao(@RequestParam String orderId,
                                                  @RequestParam("pg_token") String pgToken) throws Exception {
        String tid = tidByOrderId.get(orderId).orElse(null);
        if (tid == null) {
            return html(DemoPage.result(false, "주문을 찾을 수 없습니다", DemoPage.row("주문번호", orderId)));
        }
        JsonNode approved = post("/online/v1/payment/approve", KAKAO_AUTH, """
                {"cid":"%s","tid":"%s","partner_order_id":"%s","partner_user_id":"demo_user",
                 "pg_token":"%s"}"""
                .formatted(KAKAO_CID, tid, orderId, pgToken));
        if (approved.has("error_code")) {
            releaseStock(orderId, "승인 실패");
            return html(DemoPage.result(false, "승인 실패",
                    DemoPage.row("error_code", approved.path("error_code").asString())
                            + DemoPage.row("error_message", approved.path("error_message").asString())));
        }
        Order order = orders.removeAndGet(orderId).orElse(null);
        return html(DemoPage.result(true, "결제가 완료됐습니다",
                DemoPage.row("PG", "카카오페이")
                        + DemoPage.row("상품", order == null ? "-" : order.productName())
                        + DemoPage.row("수량", order == null ? "-" : order.quantity() + "개")
                        + DemoPage.row("주문번호", approved.path("partner_order_id").asString())
                        + DemoPage.row("결제금액", approved.path("amount").path("total").asLong() + "원")
                        + DemoPage.row("aid", approved.path("aid").asString())
                        + DemoPage.row("tid", approved.path("tid").asString())
                        + DemoPage.row("승인시각", approved.path("approved_at").asString())));
    }

    @GetMapping(value = "/mock/demo/return/fail", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> returnFail(@RequestParam(required = false) String code,
                                             @RequestParam(required = false) String message,
                                             @RequestParam(required = false) String orderId) {
        // 결제가 안 됐으니 잡아둔 재고를 돌려놓는다
        releaseStock(orderId, "결제 미완료");
        // 사용자 취소(PAY_PROCESS_CANCELED)일 때는 규격상 orderId 가 오지 않는다
        String rows = DemoPage.row("code", code == null ? "(없음)" : code)
                + DemoPage.row("message", message == null ? "(없음)" : message)
                + DemoPage.row("주문번호", orderId == null ? "(전달되지 않음)" : orderId);
        return html(DemoPage.result(false, "결제가 완료되지 않았습니다", rows));
    }

    private void releaseStock(String orderId, String reason) {
        if (orderId == null) {
            return;
        }
        // 꺼내면서 지운다 — 동시에 여러 번 들어와도 값을 받는 쪽은 하나뿐이다.
        // 조회 후 삭제로 하면 둘 다 값을 보고 각자 돌려줘 재고가 부풀어 오른다.
        orders.removeAndGet(orderId).ifPresent(order -> {
            catalog.release(order.productId(), order.quantity());
            log.info("[shop ]   재고 복구 orderId={} {} x{} ({}) → 재고 {}",
                    orderId, order.productName(), order.quantity(), reason,
                    catalog.stockOf(order.productId()));
        });
    }

    private JsonNode post(String path, String auth, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl.resolve(path)))
                .header("Authorization", auth)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return objectMapper.readTree(response.body());
    }

    private ResponseEntity<String> html(String body) {
        return ResponseEntity.ok().contentType(HTML_UTF8).body(body);
    }

    private ResponseEntity<String> htmlStatus(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(HTML_UTF8).body(body);
    }

    private ResponseEntity<Void> seeOther(String url) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(url)).build();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
