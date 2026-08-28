package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;

import dev.paylab.mockpg.toss.repository.TossIdempotencyRepository;
import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.ObjectMapper;

// "첫 요청이 처리 중일 때 같은 키로 다시 오면 409" 는 진짜 동시성이라 MockMvc 로는 증명할 수 없다.
// 장애 주입(RESPONSE_DELAY)으로 첫 요청을 붙잡아 두고 그 사이에 재요청을 보낸다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TossIdempotencyConcurrentTest {

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));

    @LocalServerPort
    int port;

    @Autowired
    TossPaymentRepository paymentRepository;

    @Autowired
    TossIdempotencyRepository idempotencyRepository;

    @Autowired
    ObjectMapper objectMapper;

    HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        paymentRepository.clear();
        idempotencyRepository.clear();
        client = HttpClient.newHttpClient();
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());
    }

    @AfterEach
    void tearDown() throws Exception {
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest confirmRequest(String idempotencyKey) {
        return HttpRequest.newBuilder(uri("/v1/payments/confirm"))
                .header("Authorization", AUTH)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"paymentKey\":\"pay_c\",\"orderId\":\"order_c\",\"amount\":10000}"))
                .build();
    }

    @Test
    void 첫_요청이_처리_중이면_같은_키의_재요청은_409() throws Exception {
        // 첫 요청을 1.5초 붙잡는다
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"fault\":\"RESPONSE_DELAY\",\"delayMillis\":1500}")));

        CompletableFuture<HttpResponse<String>> first =
                client.sendAsync(confirmRequest("key-race"), HttpResponse.BodyHandlers.ofString());
        Thread.sleep(300);

        HttpResponse<String> retry = send(HttpRequest.newBuilder(confirmRequest("key-race"), (k, v) -> true));
        assertThat(retry.statusCode()).isEqualTo(409);
        assertThat(objectMapper.readTree(retry.body()).path("code").asString())
                .isEqualTo("IDEMPOTENT_REQUEST_PROCESSING");

        // 첫 요청은 정상적으로 끝난다
        assertThat(first.get().statusCode()).isEqualTo(200);

        // 처리가 끝난 뒤의 재요청은 409 가 아니라 최초 응답 재생이다
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());
        HttpResponse<String> afterDone =
                send(HttpRequest.newBuilder(confirmRequest("key-race"), (k, v) -> true));
        assertThat(afterDone.statusCode()).isEqualTo(200);
        assertThat(afterDone.body()).isEqualTo(first.get().body());
    }

    @Test
    void 타임아웃으로_응답을_못_받아도_같은_키로_재시도하면_이중_결제가_없다() throws Exception {
        // A3 의 응답 유실 시나리오 위에서 멱등키가 하는 일이 이것이다.
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"fault\":\"RESPONSE_DELAY\",\"delayMillis\":1200}")));

        CompletableFuture<HttpResponse<String>> lost =
                client.sendAsync(confirmRequest("key-lost"), HttpResponse.BodyHandlers.ofString());
        lost.get();  // 서버 처리가 끝날 때까지 기다린다 (클라이언트는 이미 포기했다고 가정)
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());

        HttpResponse<String> retried =
                send(HttpRequest.newBuilder(confirmRequest("key-lost"), (k, v) -> true));
        assertThat(retried.statusCode()).isEqualTo(200);

        // 결제는 정확히 한 번만 일어났다 — 승인 시각과 거래키가 최초와 같다
        HttpResponse<String> found = send(HttpRequest.newBuilder(uri("/v1/payments/pay_c"))
                .header("Authorization", AUTH).GET());
        assertThat(objectMapper.readTree(found.body()).path("lastTransactionKey").asString())
                .isEqualTo(objectMapper.readTree(retried.body()).path("lastTransactionKey").asString());
    }
}
