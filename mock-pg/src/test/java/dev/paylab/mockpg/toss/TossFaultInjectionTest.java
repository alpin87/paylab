package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 타임아웃·응답 유실은 MockMvc 로 증명할 수 없다 — 실제 포트에 실제 HTTP 클라이언트로 검증한다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TossFaultInjectionTest {

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));

    @LocalServerPort
    int port;

    @Autowired
    TossPaymentRepository repository;

    @Autowired
    ObjectMapper objectMapper;

    HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        repository.clear();
        client = HttpClient.newHttpClient();
        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void configureFault(String fault, long delayMillis) throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"fault\":\"%s\",\"delayMillis\":%d}".formatted(fault, delayMillis))));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    private HttpRequest.Builder confirmRequest(String paymentKey, String orderId, long amount) {
        return HttpRequest.newBuilder(uri("/v1/payments/confirm"))
                .header("Authorization", AUTH)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"paymentKey\":\"%s\",\"orderId\":\"%s\",\"amount\":%d}"
                                .formatted(paymentKey, orderId, amount)));
    }

    private HttpRequest.Builder findRequest(String paymentKey) {
        return HttpRequest.newBuilder(uri("/v1/payments/" + paymentKey))
                .header("Authorization", AUTH)
                .GET();
    }

    private void partialCancel(String paymentKey, long amount) throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/v1/payments/" + paymentKey + "/cancel"))
                .header("Authorization", AUTH)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"cancelReason\":\"부분 취소로 응답 본문을 키운다\",\"cancelAmount\":%d}".formatted(amount))));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void 응답_지연_장애는_처리는_그대로_두고_응답만_늦춘다() throws Exception {
        configureFault("RESPONSE_DELAY", 400);

        long before = System.nanoTime();
        HttpResponse<String> response = send(confirmRequest("pay_f1", "order_f1", 10000));
        long elapsedMillis = (System.nanoTime() - before) / 1_000_000;

        assertThat(elapsedMillis).isGreaterThanOrEqualTo(400);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(response.body()).path("status").asString()).isEqualTo("DONE");
    }

    @Test
    void 오xx_장애는_처리_없이_토스_규격_500으로_거절한다() throws Exception {
        configureFault("SERVER_ERROR", 0);

        HttpResponse<String> response = send(confirmRequest("pay_f2", "order_f2", 10000));
        assertThat(response.statusCode()).isEqualTo(500);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.path("code").asString()).isEqualTo("FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING");

        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());
        HttpResponse<String> find = send(findRequest("pay_f2"));
        assertThat(find.statusCode()).isEqualTo(404);
    }

    @Test
    void 응답_본문이_톰캣_출력_버퍼를_넘어도_지연이_유지된다() throws Exception {
        // 취소 내역을 쌓아 응답을 8KB 이상으로 키운다. 예전 구현은 이 경계를 넘는 순간
        // 본문이 이미 나가버려 클라이언트가 지연을 겪지 않았다.
        send(confirmRequest("pay_f6", "order_f6", 100000));
        for (int i = 0; i < 60; i++) {
            partialCancel("pay_f6", 100);
        }
        HttpResponse<String> beforeFault = send(findRequest("pay_f6"));
        assertThat(beforeFault.body().length()).isGreaterThan(8192);

        configureFault("RESPONSE_DELAY", 500);
        long before = System.nanoTime();
        // 전체 수신 시간이 아니라 응답 헤더가 도착한 시각을 재야 한다. 본문을 끝까지 기다리면
        // "헤더와 본문 대부분은 즉시 나가고 마지막 조각만 늦는" 상태도 지연으로 보인다.
        HttpResponse<Flow.Publisher<List<ByteBuffer>>> response = client.sendAsync(
                findRequest("pay_f6").build(), HttpResponse.BodyHandlers.ofPublisher()).get();
        long headerMillis = (System.nanoTime() - before) / 1_000_000;
        drain(response.body());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(headerMillis).isGreaterThanOrEqualTo(500);
    }

    private void drain(Flow.Publisher<List<ByteBuffer>> body) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        body.subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(List<ByteBuffer> item) {
            }

            @Override
            public void onError(Throwable throwable) {
                done.countDown();
            }

            @Override
            public void onComplete() {
                done.countDown();
            }
        });
        done.await(5, TimeUnit.SECONDS);
    }

    @Test
    void 장애가_주입된_중에도_라이브_키는_거절된다() throws Exception {
        configureFault("SERVER_ERROR", 0);

        String liveKey = "Basic " + Base64.getEncoder()
                .encodeToString("sk_live_paylab:".getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> withLiveKey = send(HttpRequest.newBuilder(uri("/v1/payments/pay_f7"))
                .header("Authorization", liveKey)
                .GET());
        assertThat(withLiveKey.statusCode()).isEqualTo(401);

        HttpResponse<String> withoutKey = send(HttpRequest.newBuilder(uri("/v1/payments/pay_f7")).GET());
        assertThat(withoutKey.statusCode()).isEqualTo(401);
    }

    @Test
    void 타임아웃_후_성공_승인은_됐지만_응답은_유실된다() throws Exception {
        configureFault("RESPONSE_DELAY", 1500);

        assertThatThrownBy(() -> client.send(
                confirmRequest("pay_f3", "order_f3", 10000).timeout(Duration.ofMillis(300)).build(),
                HttpResponse.BodyHandlers.ofString()))
                .isInstanceOf(HttpTimeoutException.class);

        send(HttpRequest.newBuilder(uri("/mock/toss/fault-settings")).DELETE());
        HttpResponse<String> find = send(findRequest("pay_f3"));
        assertThat(find.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(find.body()).path("status").asString()).isEqualTo("DONE");
    }
}
